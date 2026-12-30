package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleOperatingConstants;
import java.util.List;

/**
 * 经营总览/汇总的全期预估段 (ticket 08): 数值取自项目全期预估与经营核算 (ticket 07),
 * scope/label 明确标识为项目全期, 不随统计期逐月叠加; 未知保留 null 且 known=false.
 * 收入侧金额/预计结余/结果判定 HIDE (仅 money 基线可见), 支出侧沿用执行侧 VISIBLE 口径.
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleOperatingConstants.KEY_OVERVIEW)
public record OperatingForecastView(String scope, String label,
        boolean revenueOriginalKnown,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String revenueOriginalAmount,
        boolean revenueConfirmedKnown,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String revenueConfirmedAmount,
        boolean revenueRemainingKnown,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String revenueRemainingAmount,
        boolean revenueLatestKnown,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String revenueLatestAmount,
        boolean revenueDeviationKnown,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String revenueDeviationAmount,
        boolean expenseOriginalKnown,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String expenseOriginalAmount,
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
        boolean expenseLatestKnown,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String expenseLatestAmount,
        boolean expenseDeviationKnown,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String expenseDeviationAmount,
        boolean expectedBalanceKnown,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String expectedBalanceAmount,
        String accountingState, String accountingStateText, boolean workEnded,
        boolean customerSettled, boolean settlementMissing, List<String> missingSettlementMonths,
        boolean revenueConfirmed, boolean supplierCostConfirmed, boolean otherExpenseConfirmed,
        boolean expenseConfirmedComplete,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.BIZ)
        String resultState,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.BIZ)
        String resultStateText) {
}
