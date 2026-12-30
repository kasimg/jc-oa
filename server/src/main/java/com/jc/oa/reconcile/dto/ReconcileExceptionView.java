package com.jc.oa.reconcile.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.RowProjectIdsView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.common.trail.dto.TimelineRowView;
import com.jc.oa.reconcile.ReconcileConstants;
import java.util.List;

/**
 * 跨月对账异常与待办中心行 (GET /api/reconcileExceptions 列表 + /reconcileExceptionDetail 详情,
 * ticket 10): 待办 (kind=TODO) 与异常 (kind=EXCEPTION) 分开, 分类/核对状态/处理进度并列;
 * 客户侧金额/客户全称/快照 HIDE money/identity (七个 money 基线 V371 放行), 执行侧金额 VISIBLE;
 * 事件/快照/时间线已由业务留痕读服务按角色裁行脱敏。行同时实现项目并集 (projectCodes) 裁行接驳口。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ReconcileConstants.KEY_EXCEPTIONS)
public record ReconcileExceptionView(String key, String category, String categoryText, String kind,
        String kindText, String proj, String projectName, List<String> projectCodes,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.IDENTITY) String customerName,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY) String customerShort,
        String refType, String refId, String docNo, String month, String period, String dueDate,
        Integer overdueDays, String checkStatus, String progressStatus, Integer basisVersion,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String invoiceAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String linkedAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String diffAmount,
        String diffSide,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String confirmedDiff,
        String explanation, String explainedBy, String explainedAt, String confirmedBy,
        String confirmedAt, String confirmedReason, String confirmedConclusion,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String receivableAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String settleAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String customerSettledAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String overAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String applyAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String billAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String paidAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String unpaidAmount,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.MONEY) String supplierPaidAmount,
        String supplierName, String payerName, boolean open, List<ReconDiffEventView> events,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) List<ReconSnapshotView> snapshots,
        List<TimelineRowView> timeline) implements RowProjView, RowProjectIdsView {

    @Override
    public Object rowProj() {
        return proj;
    }

    @Override
    public List<String> rowProjectIds() {
        return projectCodes;
    }
}
