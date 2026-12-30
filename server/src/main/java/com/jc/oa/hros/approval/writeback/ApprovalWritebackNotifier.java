package com.jc.oa.hros.approval.writeback;

import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.event.ApprovalRejectedInput;
import com.jc.oa.hros.approval.event.ApprovalStepApprovedInput;
import com.jc.oa.hros.approval.event.ApprovalSubmittedInput;
import com.jc.oa.hros.approval.event.ApprovalUndoneInput;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 审批回写统一分发器 (2026-11-03 表单回写策略化刀): 全域唯一 {@code @TransactionalEventListener},
 * 消费审批五时点事件 (刀2 补齐: 提交/中间节点通过/撤销 与既有的整单通过/驳回), 按 formType
 * 分发到各域 {@link ApprovalWritebackHandler} —— 原 attendance×2 / asset / payroll 四监听器
 * 各挂监听注解 + 裸 switch 的散点形态收敛于此。
 *
 * <p>注册表 = Spring 收集全部 handler bean 构造期建 Map (重复声明同码 → Collectors.toMap
 * 重复键 IllegalStateException 启动即炸); 无 handler 的码位 = 「声明不回写」型
 * ({@link #NO_WRITEBACK_TYPES}, 2026-11-04 联动刀后为空集), 通过走留痕跳过, 驳回静默
 * (照 payroll 原不匹配 return 语义)。守卫测试钉全码位登记
 * ({@code ApprovalWritebackRegistryGuardTest}): 枚举全集 = handler 承接并集 ∪ 显式不回写, 缺一即红。</p>
 *
 * <p>自定义型 (form_type ≥ {@link ApprovalCtrlConstants#CUSTOM_FORM_TYPE_BASE} 动态发号,
 * 不在静态码位) 兜底路由: 静态码表 miss 且过基线时, supportsCustomType() 覆写 true 的
 * handler 全量接 (各自行判型; 刀3 起财务域落地真消费方)。五时点中提交/中间通过/撤销
 * 当下无覆写消费方, 分发静默。</p>
 *
 * <p>行为与原四监听器一致, 仅两处日志清理: ① 有 handler 的型不再打 attendance 旧 default 的
 * 「暂忽略」误导留痕 (原 attendance 主监听器对 40~44/100~103 同时留痕+处理); ② 驳回无 handler
 * 静默 (原各监听器驳回分支均静默)。订阅语义逐字保留: BEFORE_COMMIT + fallbackExecution,
 * handler 抛 BizException 整体回滚。</p>
 */
@Slf4j
@Component
public class ApprovalWritebackNotifier {

    /**
     * 显式声明「审批无回写后果」的码位 (漏声明守卫测试红): 10公出/11出差 —— 原 handler 只做
     * 即时重算 (V222 统一结算刀摘回写自动重算, 公差 min 由日结重算时从已批单只读派生, 无账务
     * 动作), 整类删除后登记于此。历史: 原人事四型 1录用/2转正/3离职/4调岗 V143 沙箱定案
     * 「纯展示不闸」, 2026-11-04 审批完结联动刀翻案为全自动生效, 各配 {@code personnel.writeback}
     * 四 handler; V162 离职独立监听器同步收拢进注册表。
     */
    public static final Set<Integer> NO_WRITEBACK_TYPES = Set.of(
            ApprovalTypeEnum.TRIP.code(), ApprovalTypeEnum.BUSINESS_TRIP.code());

    private final Map<Integer, ApprovalWritebackHandler> registry;
    /** 自定义型兜底承接 handler (supportsCustomType 覆写 true; 静态码表 miss 且 ≥ 基线时全量调) */
    private final List<ApprovalWritebackHandler> customHandlers;

    public ApprovalWritebackNotifier(List<ApprovalWritebackHandler> handlers) {
        this.registry = handlers.stream()
                .flatMap(h -> h.supports().stream().map(code -> Map.entry(code, h)))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        this.customHandlers = handlers.stream()
                .filter(ApprovalWritebackHandler::supportsCustomType).toList();
    }

    /**
     * 分发目标解析: 静态码表优先 (一码一 handler); miss 且码位过自定义发号基线 = 自定义型,
     * 兜底 handler 全量接 (各自行判型); 内置型 miss (NO_WRITEBACK 声明型) = 空表留痕/静默。
     */
    private List<ApprovalWritebackHandler> handlersOf(Integer formType) {
        ApprovalWritebackHandler handler = formType == null ? null : registry.get(formType);
        if (handler != null) {
            return List.of(handler);
        }
        return formType != null && formType >= ApprovalCtrlConstants.CUSTOM_FORM_TYPE_BASE
                ? customHandlers : List.of();
    }

    /** 整单通过: 分发; 无承接 = 声明不回写, 留痕跳过 (照原 attendance default) */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT, fallbackExecution = true)
    public void onApproved(ApprovalApprovedInput event) {
        List<ApprovalWritebackHandler> handlers = handlersOf(event.formType());
        if (handlers.isEmpty()) {
            log.info(ApprovalConstants.LOG_FOLLOWUP_DEFERRED, event.formId(), event.formType());
            return;
        }
        handlers.forEach(h -> h.onApproved(event));
    }

    /** 整单驳回: 有覆写的型分发 (现仅薪酬 103 发放批 2→4), 其余静默 (原驳回消费方仅 payroll) */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT, fallbackExecution = true)
    public void onRejected(ApprovalRejectedInput event) {
        handlersOf(event.formType()).forEach(h -> h.onRejected(event));
    }

    /** 单提交 (刀2 五时点): 当下无覆写消费方, 分发静默 */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT, fallbackExecution = true)
    public void onSubmitted(ApprovalSubmittedInput event) {
        handlersOf(event.formType()).forEach(h -> h.onSubmitted(event));
    }

    /** 中间节点通过 (刀2 五时点): 当下无覆写消费方, 分发静默 */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT, fallbackExecution = true)
    public void onStepApproved(ApprovalStepApprovedInput event) {
        handlersOf(event.formType()).forEach(h -> h.onStepApproved(event));
    }

    /** 撤销 (刀2 五时点): 当下无覆写消费方, 分发静默 */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT, fallbackExecution = true)
    public void onUndone(ApprovalUndoneInput event) {
        handlersOf(event.formType()).forEach(h -> h.onUndone(event));
    }
}
