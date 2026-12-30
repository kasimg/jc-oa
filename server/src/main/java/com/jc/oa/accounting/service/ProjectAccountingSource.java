package com.jc.oa.accounting.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.accounting.entity.AccountingConfirmEntity;
import com.jc.oa.accounting.entity.ForecastAdjustmentEntity;
import com.jc.oa.accounting.entity.ForecastOriginalEntity;
import com.jc.oa.accounting.mapper.AccountingConfirmMapper;
import com.jc.oa.accounting.mapper.AccountingExpenseRefMapper;
import com.jc.oa.accounting.mapper.AccountingExpenseRefMapper.ProjectExpenseRef;
import com.jc.oa.accounting.mapper.AccountingInternalSettleRefMapper;
import com.jc.oa.accounting.mapper.AccountingInternalSettleRefMapper.InternalSettleRef;
import com.jc.oa.accounting.mapper.AccountingProjectRefMapper;
import com.jc.oa.accounting.mapper.AccountingProjectRefMapper.ProjectRef;
import com.jc.oa.accounting.mapper.AccountingReimRefMapper;
import com.jc.oa.accounting.mapper.AccountingReimRefMapper.ApprovedReimRef;
import com.jc.oa.accounting.mapper.AccountingSettleRefMapper;
import com.jc.oa.accounting.mapper.AccountingSettleRefMapper.CustomerSettleRef;
import com.jc.oa.accounting.mapper.AccountingSettleRefMapper.SettledApplyRef;
import com.jc.oa.accounting.mapper.ForecastAdjustmentMapper;
import com.jc.oa.accounting.mapper.ForecastOriginalMapper;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 项目经营核算事实装载: 项目主档/状态 + 客户结算 + 已结算供应商申请明细 + 已终审报销 +
 * 项目专项费用与报销关联去重 + 预估原值/调整历史/人工确认; 只装事实不计算。
 */
@Component
@RequiredArgsConstructor
class ProjectAccountingSource {

    private final AccountingProjectRefMapper projectRefMapper;
    private final AccountingSettleRefMapper settleRefMapper;
    private final AccountingReimRefMapper reimRefMapper;
    private final AccountingExpenseRefMapper expenseRefMapper;
    private final AccountingInternalSettleRefMapper internalSettleRefMapper;
    private final ForecastOriginalMapper originalMapper;
    private final ForecastAdjustmentMapper adjustmentMapper;
    private final AccountingConfirmMapper confirmMapper;

    /** 单项目事实快照 */
    record Snapshot(ProjectRef project, List<CustomerSettleRef> customers,
            List<SettledApplyRef> applies, List<ApprovedReimRef> reims,
            List<ProjectExpenseRef> expenses, Set<String> linkedReims,
            List<InternalSettleRef> internalSettlements,
            List<ForecastOriginalEntity> originals, List<ForecastAdjustmentEntity> adjustments,
            List<AccountingConfirmEntity> confirms) {
    }

    /** 按项目 id 装载 (查无返回 null) */
    Snapshot load(Long projectId) {
        ProjectRef project = projectRefMapper.byId(projectId);
        if (project == null) {
            return null;
        }
        List<CustomerSettleRef> customers = settleRefMapper.customerSettlements(projectId);
        List<SettledApplyRef> applies = settleRefMapper.settledApplyLines(projectId);
        List<ApprovedReimRef> reims = reimRefMapper.approvedProjectReims(projectId);
        List<ProjectExpenseRef> expenses = expenseRefMapper.projectExpenses(projectId);
        Set<String> linkedReims = Set.copyOf(expenseRefMapper.linkedReimCodes());
        List<InternalSettleRef> internalSettlements = internalSettleRefMapper.activeSettlements(projectId);
        List<ForecastOriginalEntity> originals = originalMapper.selectList(
                Wrappers.<ForecastOriginalEntity>lambdaQuery()
                        .eq(ForecastOriginalEntity::getProjectId, projectId)
                        .orderByAsc(ForecastOriginalEntity::getId));
        List<ForecastAdjustmentEntity> adjustments = adjustmentMapper.selectList(
                Wrappers.<ForecastAdjustmentEntity>lambdaQuery()
                        .eq(ForecastAdjustmentEntity::getProjectId, projectId)
                        .orderByAsc(ForecastAdjustmentEntity::getId));
        List<AccountingConfirmEntity> confirms = confirmMapper.selectList(
                Wrappers.<AccountingConfirmEntity>lambdaQuery()
                        .eq(AccountingConfirmEntity::getProjectId, projectId)
                        .orderByAsc(AccountingConfirmEntity::getId));
        return new Snapshot(project, customers, applies, reims, expenses, linkedReims,
                internalSettlements, originals, adjustments, confirms);
    }
}
