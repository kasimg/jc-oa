package com.jc.oa.accounting.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * 项目全期预估与经营核算行 (GET /api/projectForecast 与写端点回读同形):
 * 收入/支出各自呈现原始预估、已确认、剩余预估、最新预估、偏差与调整历史; 经营核算状态独立于
 * 项目阶段/开票/收付款; 未结算收入为 null 且不按零元判亏损, unknown 明确标为未知不用零补齐。
 * 收入侧金额/依据/调整历史、预计结余、已确认结余与结果判定 HIDE (默认仅 money 基线可见, PM/执行侧看不到);
 * 支出侧金额与调整历史 VISIBLE (沿用对账台账执行侧可见口径)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ProjectAccountingConstants.KEY_FORECAST)
public record ProjectForecastRowView(String project, String projectName,
        String accountingState, String accountingStateText, boolean workEnded,
        boolean customerSettled, boolean settlementMissing, List<String> missingSettlementMonths,
        boolean revenueConfirmed, boolean supplierCostConfirmed, boolean otherExpenseConfirmed,
        boolean expenseConfirmedComplete,
        boolean revenueOriginalKnown,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String revenueOriginalAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.NOTE)
        String revenueOriginalBasis,
        String revenueOriginalBy, String revenueOriginalAt,
        boolean revenueConfirmedKnown,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String revenueConfirmedAmount,
        boolean revenueRemainingKnown,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String revenueRemainingAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.NOTE)
        String revenueRemainingBasis,
        String revenueRemainingBy, String revenueRemainingAt,
        boolean revenueLatestKnown,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String revenueLatestAmount,
        boolean revenueDeviationKnown,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String revenueDeviationAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.BIZ)
        List<ForecastAdjustmentView> revenueAdjustments,
        boolean expenseOriginalKnown,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String expenseOriginalAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.NOTE)
        String expenseOriginalBasis,
        String expenseOriginalBy, String expenseOriginalAt,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String expenseConfirmedAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String supplierCostAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String otherExpenseAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String internalBaseCostAmount,
        boolean expenseRemainingKnown,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String expenseRemainingAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.NOTE)
        String expenseRemainingBasis,
        String expenseRemainingBy, String expenseRemainingAt,
        boolean expenseLatestKnown,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String expenseLatestAmount,
        boolean expenseDeviationKnown,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String expenseDeviationAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.BIZ)
        List<ForecastAdjustmentView> expenseAdjustments,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.BIZ)
        String resultState,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.BIZ)
        String resultStateText,
        boolean expectedBalanceKnown,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String expectedBalanceAmount,
        boolean confirmedBalanceKnown,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String confirmedBalanceAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.BIZ)
        List<ConfirmView> confirmations) implements RowProjView {

    @Override
    public Object rowProj() {
        return project;
    }

    /** 剩余预估调整历史一行 (最新在后) */
    public record ForecastAdjustmentView(String id, String amount, boolean unknown, String basis,
            String operatorName, String createdAt) {
    }

    /** 经营核算人工确认项一行 */
    public record ConfirmView(String item, String itemText, String basis, String operatorName,
            String createdAt) {
    }
}
