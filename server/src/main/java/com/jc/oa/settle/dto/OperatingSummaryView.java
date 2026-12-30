package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleOperatingConstants;
import java.util.List;

/**
 * 经营总览汇总 (GET /api/operatingSummary, 与 operatingOverview 同读键/同脱敏, ticket 08):
 * 预估收支 (项目全期, 不逐月叠加)、已确认收支、实际收付 (客户回款/逐笔供应商实付/已付费用现金)、
 * 待收待付期末余额四段并列; 供应商三口径分开: 逐笔供应商实付 supplierPaidCash (实际打款日)、
 * 供应商实付(项目口径) period.supplierPaid (整单付清月)、供应商实际未付余额 supplierActualUnpaid (截至期末);
 * 待归属费用/公司公共费用独立列示; 异常四类分别计数, 约定期限内待收计入 pendingCollectionCount.
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleOperatingConstants.KEY_OVERVIEW)
public record OperatingSummaryView(String periodType, String from, String to, List<String> months,
        boolean fullPeriod, String asOf, int projectCount, String forecastScope, String forecastLabel,
        OperatingForecastView forecast, OperatingMetricsView period,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String supplierPaidCash,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String supplierActualUnpaid,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String supplierBillUnpaidBalance,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String supplierUnbilledSettled,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String supplierFormedUnpaid,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String supplierPartialRemaining,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String pendingExpenseAmount, int pendingExpenseCount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String pendingExpenseCashPaid,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String publicExpenseAmount, int publicExpenseCount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String publicExpenseCashPaid,
        int abnormalLossCount, int abnormalCostOverCount, int abnormalOverdueCount,
        int abnormalSettlementMissingCount, int pendingCollectionCount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String overdueAmount) {
}
