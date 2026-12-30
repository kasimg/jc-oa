package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.settle.SettleReconcileConstants;
import java.util.List;

/**
 * 项目月度对账台账行 (GET /api/reconcileLedger, reconcile ticket 08):
 * 每个项目×自然月一行, 五项金额并列 + 差额/结余/期末余额。
 * 客户侧金额 (项目应收/我方开票/客户回款/含客户差额与结余/客户全称) HIDE 登记, 基线仅七个 money 角色可见;
 * 执行侧金额 (供应商应付/待结算/实付/项目应付/项目未付清) VISIBLE (项目经理按项目范围可见执行侧)。
 * 缺少客户结算 projectReceivable 为 null 且 customerSettled=false; 已保存零元为 "0.00" 且 true。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = SettleReconcileConstants.KEY_LEDGER)
public record ReconcileLedgerRowView(String month, String proj, String projectName,
        String customer,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.IDENTITY) String customerName,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY) String customerShort,
        String industry, List<String> tags, String owner, List<String> owners, String pm,
        String metadataSource, boolean needsVerify, List<String> pendingVerify,
        boolean customerSettled, String customerSettlementState,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String projectReceivable,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String ourInvoiced,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String customerReceived,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String supplierPayable,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String pendingTotal,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String supplierPaid,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String customerSettleMinusPaid,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String receivedMinusPaid,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String dualDiff,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String otherPayable,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String projectPayable,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String internalBaseCost,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String projectBalance,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String projectUnsettled)
        implements RowProjView {

    /** mine 项目并集裁行: 行 proj = 项目编号 */
    @Override
    public Object rowProj() {
        return proj;
    }
}
