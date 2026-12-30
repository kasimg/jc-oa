package com.jc.oa.hros.approval.writeback;

import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.event.ApprovalRejectedInput;
import com.jc.oa.hros.approval.event.ApprovalStepApprovedInput;
import com.jc.oa.hros.approval.event.ApprovalSubmittedInput;
import com.jc.oa.hros.approval.event.ApprovalUndoneInput;
import java.util.Collection;

/**
 * 审批回写策略接口 (2026-11-03 表单回写策略化刀): 各域按 formType 注册「审批通过/驳回后的业务后果」,
 * 由 {@link ApprovalWritebackNotifier} 统一分发 —— 原 attendance×2 / asset / payroll 四个监听器的
 * 散点 switch 收敛单源, 新增一种回写型 = 新增一个实现类, 漏登记被守卫测试红点名
 * ({@code ApprovalWritebackRegistryGuardTest})。
 *
 * <p>实现归各业务域 (attendance/asset/payroll), 只 import 本接口与事件 record ——
 * 依赖方向域→approval 单向不变 (approval 不 import 各域实现, Spring 集合注入反转)。
 * 重复声明同码 = 启动即炸 (dispatcher 注册表构造期重复键)。</p>
 *
 * <p>事务语义与原监听器逐字一致: 分发器挂 BEFORE_COMMIT 同事务消费, handler 抛
 * BizException = 审批整体回滚 (监听失败不落终态)。onRejected 默认空 = 驳回零副作用
 * (照 asset 原「不订阅驳回事件」语义); 需要驳回后果的型自行覆写 (现仅薪酬 103 发放批 2→4)。
 * 刀2 五时点补齐: onSubmitted/onStepApproved/onUndone 默认空 —— 五时点事件全量发布,
 * 当下无覆写消费方, 分发静默, 刀3 起财务域 handler 订阅。</p>
 *
 * <p>自定义型 (form_type 服务端 2000 起动态发号, 不在 ApprovalTypeEnum 静态码位) 的
 * 承接形态: supportsCustomType() 覆写 true 的 handler 承接全部自定义型 —— 注册表按
 * 静态码 miss 且码位过自定义基线时兜底路由 (分发顺序 = 静态码表优先, 自定义兜底其后)。</p>
 */
public interface ApprovalWritebackHandler {

    /** 本 handler 承接的 formType 码集 (ApprovalTypeEnum 码位; 一个实现可承接多型, 如公出/出差共用) */
    Collection<Integer> supports();

    /** 审批整单通过后果 (原监听器 onApproved 平移, 逻辑零改动) */
    void onApproved(ApprovalApprovedInput event);

    /** 审批整单驳回后果, 默认零副作用 */
    default void onRejected(ApprovalRejectedInput event) {
    }

    /** 单提交后果 (刀2 五时点), 默认零副作用 */
    default void onSubmitted(ApprovalSubmittedInput event) {
    }

    /** 中间节点通过后果 (刀2 五时点), 默认零副作用 */
    default void onStepApproved(ApprovalStepApprovedInput event) {
    }

    /** 撤销后果 (刀2 五时点), 默认零副作用 */
    default void onUndone(ApprovalUndoneInput event) {
    }

    /** 自定义型兜底承接 (刀2): 覆写 true = 承接全部自定义型事件; 静态码表优先, 兜底其后 */
    default boolean supportsCustomType() {
        return false;
    }
}
