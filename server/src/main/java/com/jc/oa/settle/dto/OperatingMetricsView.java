package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleOperatingConstants;

/**
 * 经营总览期间发生额与期末余额段 (ticket 08):
 * 已确认收支与台账同源 (项目应收/我方开票/客户回款/供应商应付/待结算/供应商实付(项目口径)/其他应付/项目应付/双侧结算差额/项目结余);
 * 实际收付按实际到账/付款日 (客户回款/已付费用现金/报销现金); 期末余额取期末 (未回款/项目未付清结算金额).
 * 客户侧金额 HIDE (仅 money 基线可见), 执行侧金额 VISIBLE; 缺失应收为 null 不按零判亏损.
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleOperatingConstants.KEY_OVERVIEW)
public record OperatingMetricsView(boolean customerSettled, boolean settlementMissing,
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
        String customerUnreceived,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY)
        String projectUnsettled) {
}
