package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleOperatingConstants;

/**
 * 多维经营分析指标段 (ticket 08): 同一行承载本期/环比上期/同比去年同期的指标对比;
 * 全期预估 (revenueLatest/expenseLatest 等) 只在本期段出数, 不逐月叠加;
 * 移动端待收待付余额取各窗口期末; 客户侧金额 HIDE, 执行侧 VISIBLE.
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleOperatingConstants.KEY_ANALYSIS)
public record OperatingAnalysisMetricsView(boolean customerSettled, boolean settlementMissing,
        boolean loss, boolean costOverForecast, boolean overdueCollection, int overdueCount,
        int overdueDays, int pendingCollectionCount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String revenueLatestAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String revenueDeviationAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String expenseLatestAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String expenseDeviationAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String expectedBalanceAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String projectReceivable,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String ourInvoiced,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String customerReceived,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String supplierPayable,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String pendingTotal,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String supplierPaid,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String supplierPaidCash,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String otherPayable,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String projectPayable,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String internalBaseCost,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String dualDiff,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String projectBalance,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String expenseCashPaid,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String reimCashPaid,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String expenseAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String customerUnreceived,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String projectUnsettled,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String supplierActualUnpaid,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String overdueAmount) {
}
