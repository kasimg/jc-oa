package com.jc.oa.reconcile.mapping;

import com.jc.oa.common.trail.dto.TimelineRowView;
import com.jc.oa.reconcile.dto.ReconDiffEventView;
import com.jc.oa.reconcile.dto.ReconSnapshotView;
import com.jc.oa.reconcile.dto.ReconcileExceptionView;
import java.util.List;

/**
 * 对账异常中心行装配 (ticket 10): 统一空集合/空串缺省, 供各分类构造器填充后一次成行。
 */
public final class ReconcileExceptionMapping {

    private ReconcileExceptionMapping() {
    }

    /** 详情行附带项目时间线 (已由业务留痕读服务按角色裁行脱敏) */
    public static ReconcileExceptionView withTimeline(ReconcileExceptionView v,
            List<TimelineRowView> timeline) {
        return copy(v, v.projectCodes(), timeline);
    }

    /** 多项目单据按角色可见范围裁项目编号后成行 */
    public static ReconcileExceptionView withProjectCodes(ReconcileExceptionView v,
            List<String> projectCodes) {
        return copy(v, projectCodes, v.timeline());
    }

    private static ReconcileExceptionView copy(ReconcileExceptionView v, List<String> projectCodes,
            List<TimelineRowView> timeline) {
        return new ReconcileExceptionView(v.key(), v.category(), v.categoryText(), v.kind(),
                v.kindText(), v.proj(), v.projectName(), projectCodes, v.customerName(),
                v.customerShort(), v.refType(), v.refId(), v.docNo(), v.month(), v.period(),
                v.dueDate(), v.overdueDays(), v.checkStatus(), v.progressStatus(),
                v.basisVersion(), v.invoiceAmount(), v.linkedAmount(), v.diffAmount(), v.diffSide(),
                v.confirmedDiff(), v.explanation(), v.explainedBy(), v.explainedAt(),
                v.confirmedBy(), v.confirmedAt(), v.confirmedReason(), v.confirmedConclusion(),
                v.receivableAmount(), v.settleAmount(), v.customerSettledAmount(), v.overAmount(),
                v.applyAmount(), v.billAmount(), v.paidAmount(), v.unpaidAmount(),
                v.supplierPaidAmount(), v.supplierName(), v.payerName(), v.open(), v.events(),
                v.snapshots(), timeline == null ? List.of() : timeline);
    }

    public static Builder builder() {
        return new Builder();
    }

    @SuppressWarnings("PMD.TooManyFields")
    public static final class Builder {
        public String key = "";
        public String category = "";
        public String categoryText = "";
        public String kind = "";
        public String kindText = "";
        public String proj = "";
        public String projectName = "";
        public List<String> projectCodes = List.of();
        public String customerName = "";
        public String customerShort = "";
        public String refType = "";
        public String refId = "";
        public String docNo = "";
        public String month = "";
        public String period = "";
        public String dueDate = "";
        public Integer overdueDays = 0;
        public String checkStatus = "";
        public String progressStatus = "";
        public Integer basisVersion = null;
        public String invoiceAmount = "";
        public String linkedAmount = "";
        public String diffAmount = "";
        public String diffSide = "";
        public String confirmedDiff = "";
        public String explanation = "";
        public String explainedBy = "";
        public String explainedAt = "";
        public String confirmedBy = "";
        public String confirmedAt = "";
        public String confirmedReason = "";
        public String confirmedConclusion = "";
        public String receivableAmount = "";
        public String settleAmount = "";
        public String customerSettledAmount = "";
        public String overAmount = "";
        public String applyAmount = "";
        public String billAmount = "";
        public String paidAmount = "";
        public String unpaidAmount = "";
        public String supplierPaidAmount = "";
        public String supplierName = "";
        public String payerName = "";
        public boolean open = true;
        public List<ReconDiffEventView> events = List.of();
        public List<ReconSnapshotView> snapshots = List.of();
        public List<TimelineRowView> timeline = List.of();

        public ReconcileExceptionView build() {
            return new ReconcileExceptionView(key, category, categoryText, kind, kindText, proj,
                    projectName, projectCodes, customerName, customerShort, refType, refId, docNo,
                    month, period, dueDate, overdueDays, checkStatus, progressStatus, basisVersion,
                    invoiceAmount, linkedAmount, diffAmount, diffSide, confirmedDiff, explanation,
                    explainedBy, explainedAt, confirmedBy, confirmedAt, confirmedReason,
                    confirmedConclusion, receivableAmount, settleAmount, customerSettledAmount,
                    overAmount, applyAmount, billAmount, paidAmount, unpaidAmount,
                    supplierPaidAmount, supplierName, payerName, open, events, snapshots, timeline);
        }
    }
}
