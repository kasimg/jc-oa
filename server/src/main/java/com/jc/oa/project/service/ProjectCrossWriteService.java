package com.jc.oa.project.service;

import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.service.ProjectAccountingWriteService;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.enums.ProjectCustomerLockTypeEnum;
import com.jc.oa.project.enums.ProjectLogActionEnum;
import com.jc.oa.project.mapper.PrjProjectMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目跨域写窄窗口 (2026-11-07 域边界从严期2包D): ar 开票/确认收款推进项目状态 + settle
 * 结算单创建留痕的唯一出口 —— 消费域不再自备 prj_project / prj_change_log 写 mapper
 * (原 ArProjectMapper / SettleProjectLogMapper 退役, 跨域 SQL 特批名单 W5 三行同刀清零)。
 * 状态机留本域: 开票推进=已对账(3)→已开票(4), 收款推进=已开票(4)→已收款(5), 消费域只见语义
 * 方法不见状态值; 推进语义照前端 arAdvanceProj: 项目恰停在原态才推 (UPDATE 带原态条件防并发
 * 硬跳), 0 行 = 原态已变/项目不存在 → false 静默不推 (契约 ar.md §5-C4 无告警照抄原站) ——
 * 与 {@link ProjectWriteService#advance} 的服务端算下一态 + status_log 双写语义不同,
 * 独立窄方法不复用。留痕走 {@link ProjectLogWriter} 统一出口 (同一张表同一种操作只有一条
 * 通道), act 收 {@link ProjectLogActionEnum} 值域, 文案与契约逐字一致。
 * 默认传播 = 与调用方同事务: 「一次写三张表」原子性由同事务保证, 消费域后续步骤失败整体回滚。
 */
@Service
@RequiredArgsConstructor
public class ProjectCrossWriteService {

    /** prj_project.status 原态 (V10 值域: 3 已对账 / 4 已开票 / 5 已收款; 消费域不见数值) */
    private static final int ST_RECONCILED = 3;
    private static final int ST_INVOICED = 4;
    private static final int ST_PAID = 5;

    private final PrjProjectMapper projectMapper;
    private final ProjectLogWriter logs;
    private final ProjectAccountingWriteService accounting;
    private final ProjectCustomerLockWriteService customerLock;

    /** 开票推进 (仅已对账→已开票); false = 项目不存在/未停在原态, 静默不推 (ar /invoice-launch ③) */
    @Transactional
    public boolean advanceOnInvoiced(long projectId, String detail) {
        return advance(projectId, ST_RECONCILED, ST_INVOICED, detail);
    }

    /** 收款推进 (仅已开票→已收款); 同上 (ar /confirm-pay) */
    @Transactional
    public boolean advanceOnReceived(long projectId, String detail) {
        return advance(projectId, ST_INVOICED, ST_PAID, detail);
    }

    /** 结算单创建留痕 (settle /create 随单同事务; act 收枚举: 草稿=存结算草稿 / 提交=发起结算申请) */
    @Transactional
    public void logSettleApply(long projectId, boolean draft, String detail) {
        logs.change(projectId, draft ? ProjectLogActionEnum.SETTLE_DRAFT : ProjectLogActionEnum.SETTLE_SUBMIT,
                null, null, null, detail);
    }

    /**
     * 财务事实 (报销/专项费用/开票/应收/回款): 锁项目行 + 幂等记永久锁定事实.
     * 写入口先调用再落业务行, 同事务失败整体回滚; 与换客户保存经项目行锁串行.
     */
    @Transactional
    public void recordFinanceFact(Long projectId, ProjectCustomerLockTypeEnum type, String source) {
        if (projectId == null) {
            return;
        }
        customerLock.lockProjectRow(projectId);
        customerLock.recordFact(projectId, type, source);
    }

    /** 基地任务日报量 > 0: 锁项目行 + 幂等记永久锁定事实 (跨域窄写, 同事务传播/回滚) */
    @Transactional
    public void recordBaseTaskDailyQty(long projectId, BigDecimal qty) {
        if (qty == null || qty.signum() <= 0) {
            return;
        }
        customerLock.lockProjectRow(projectId);
        customerLock.recordFact(projectId, ProjectCustomerLockTypeEnum.BASE_TASK_DONE, "base_task_daily");
    }

    /** 供应商结算首次正式提交: 锁项目行 + 幂等记永久锁定事实 (同事务, 失败随回滚) */
    @Transactional
    public void recordSupplierSettleSubmitted(long projectId) {
        customerLock.lockProjectRow(projectId);
        customerLock.recordFact(projectId, ProjectCustomerLockTypeEnum.SUPPLIER_SETTLE_SUBMIT,
                "settle_apply_submit");
    }

    /** 客户结算首次录入: 先锁项目行再读取客户快照, 并幂等记永久锁定事实 (同事务, 失败随回滚) */
    @Transactional
    public void recordCustomerSettle(long projectId) {
        customerLock.lockProjectRow(projectId);
        customerLock.recordFact(projectId, ProjectCustomerLockTypeEnum.CUSTOMER_SETTLE,
                "settle_customer_save");
    }

    /** 推进执行体: UPDATE 带原态条件 → 0 行静默不推; 成功才留痕 (detail=`{from} → {to}（{detail}）`) */
    private boolean advance(long projectId, int from, int to, String detail) {
        int updated = projectMapper.advanceStatus(projectId, from, to);
        if (updated > 0) {
            logs.change(projectId, ProjectLogActionEnum.ADVANCE, null, null, null,
                    String.format(ProjectConstants.FMT_STATE_CHANGE, ProjectMapping.stateText(from),
                            ProjectMapping.stateText(to), detail));
            accounting.recompute(projectId, ProjectAccountingConstants.TRIGGER_PROJECT_ADVANCE);
            return true;
        }
        return false;
    }
}
