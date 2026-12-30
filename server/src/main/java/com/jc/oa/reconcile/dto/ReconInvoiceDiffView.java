package com.jc.oa.reconcile.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.reconcile.ReconcileConstants;
import java.util.List;

/**
 * 逐票结算开票差异核对行 (读端点 /reconInvoiceDiffs 行 + 写端点回读行; ticket 07):
 * 差额 = 关联客户结算含税合计 − 发票价税合计 (未关联为空串); 核对状态与异常处理进度分开;
 * 含当前说明、当前确认、可查阅的历次确认快照与处理历史。
 * 脱敏三件套: 金额键/快照 @Masked(HIDE, money), 读键 reconInvoiceDiffs 为 money 基线补 VISIBLE (V360)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ReconcileConstants.KEY_DIFFS)
public record ReconInvoiceDiffView(String id, String invoiceId, String invoiceNo, Integer invoiceVersion,
        String issuedOn, String proj, String projectName, String customer, String customerName,
        String customerShort,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String invoiceAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String linkedAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String diffAmount,
        String diffSide, String checkStatus, String progressStatus, Integer basisVersion,
        List<String> linkedSettleIds, String explanation, String explainedBy, String explainedAt,
        String confirmedBy, String confirmedAt, String confirmedReason, String confirmedConclusion,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String confirmedDiff,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) List<ReconSnapshotView> snapshots,
        List<ReconDiffEventView> events) implements RowProjView {

    /** mine 行裁 proj 读值 (项目编号; 与 invoices/settlePayableRows 同口径) */
    @Override
    public Object rowProj() {
        return proj;
    }
}
