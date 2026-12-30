package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 异常中心逐票结算开票差异联动验收 (reconcile ticket 10 / T15/T17):
 * 核对状态与异常处理进度 (待处理/处理中/已确认/已解决) 完整呈现; 从入口填写说明、财务确认、
 * 查看确认快照与统一业务时间线; 原单更正后重新核对状态变化且历史处理记录保留。
 */
@SuppressWarnings("unchecked")
class ReconcileExceptionDiffTest extends ReconcileExceptionTestSupport {

    private static final String CODE = "PRJ-EX-DIFF";
    private static final String BIZ_POINTS = "[\"act:reconcile.explain\"]";
    private static final String FIN_POINTS = "[\"act:reconcile.explain\",\"act:reconcile.confirm\"]";

    @Test
    void diffExceptionShowsProgressExplainConfirmSnapshotReopenAndTimeline() {
        ledgerProjectAs(9121, CODE, "异常中心差异项目", PM_NICK, "商务甲", "1", null, null);
        Long periodId = savePeriodQty(cookie, CODE, "2026-11", "2026-11-01", "2026-11-07", 100);
        Map<String, Object> launched = launchInv(cookie, CODE, "EX-DIFF-1", "2026-12-05", "99.99",
                null, List.of(String.valueOf(periodId)));
        String invId = String.valueOf(((Map<String, Object>) launched.get("inv")).get("id"));
        String biz = baseSession("ex_biz_diff", "商务甲", "business", BIZ_POINTS, 1);
        String fin = baseSession("ex_fin_diff", "财务乙", "finance", FIN_POINTS, 1);
        assertInitial(biz);
        assertExplain(biz, invId);
        assertConfirm(fin, invId);
        assertResolved(fin, biz, periodId);
        assertReopened(fin, biz, periodId);
    }

    private void assertInitial(String biz) {
        Map<String, Object> row = exceptionRow(biz, "project=" + CODE, "INVOICE_DIFF", "EX-DIFF-1");
        assertThat(row).containsEntry("kind", "EXCEPTION").containsEntry("checkStatus", "待确认")
                .containsEntry("progressStatus", "待处理").containsEntry("diffAmount", "0.01")
                .containsEntry("open", true);
        Map<String, Object> detail = detailOfKey(biz, keyOf(row), "project=" + CODE);
        assertThat(detail).isNotNull();
        assertThat(listOf(detail.get("events"))).extracting(e -> e.get("eventType"))
                .contains("CREATED");
        assertThat(listOf(detail.get("timeline"))).extracting(t -> t.get("docType"))
                .contains("reconcile_diff");
    }

    private void assertExplain(String biz, String invId) {
        String explained = postAs(biz, "/api/reconcile/diff-explain",
                Map.of("invoiceId", invId, "note", "结算录入尾差，已核对"));
        assertThat(code(explained)).as(explained).isEqualTo("OK");
        Map<String, Object> row = exceptionRow(biz, "project=" + CODE, "INVOICE_DIFF", "EX-DIFF-1");
        assertThat(row).containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "处理中")
                .containsEntry("explanation", "结算录入尾差，已核对").containsEntry("explainedBy", "商务甲");
        assertThat(listOf(row.get("events"))).extracting(e -> e.get("eventType"))
                .contains("EXPLAIN");
    }

    private void assertConfirm(String fin, String invId) {
        Map<String, Object> row = exceptionRow(fin, "project=" + CODE, "INVOICE_DIFF", "EX-DIFF-1");
        int basis = ((Number) row.get("basisVersion")).intValue();
        String confirmed = postAs(fin, "/api/reconcile/diff-confirm",
                Map.of("invoiceId", invId, "basisVersion", basis, "reason", "尾差属实可接受",
                        "conclusion", "接受差异"));
        assertThat(code(confirmed)).as(confirmed).isEqualTo("OK");
        Map<String, Object> after = exceptionRow(fin, "project=" + CODE, "INVOICE_DIFF", "EX-DIFF-1");
        assertThat(after).containsEntry("checkStatus", "已确认").containsEntry("progressStatus", "已确认")
                .containsEntry("confirmedBy", "财务乙").containsEntry("confirmedConclusion", "接受差异")
                .containsEntry("confirmedDiff", "0.01").containsEntry("open", false);
        Map<String, Object> detail = detailOfKey(fin, keyOf(after), "project=" + CODE);
        assertThat(detail).isNotNull();
        assertThat(listOf(detail.get("snapshots"))).hasSize(1);
        assertThat(listOf(detail.get("timeline"))).extracting(t -> t.get("kind"))
                .contains("CONFIRM_SNAPSHOT");
        assertThat(listOf(detail.get("events"))).extracting(e -> e.get("eventType"))
                .contains("EXPLAIN", "CONFIRM");
    }

    private void assertResolved(String fin, String biz, Long periodId) {
        savePeriodQty(biz, CODE, "2026-11", "2026-11-01", "2026-11-07", 99.99, periodId,
                "商务更正结算至一致");
        Map<String, Object> resolved = exceptionRow(fin, "project=" + CODE,
                "INVOICE_DIFF", "EX-DIFF-1");
        assertThat(resolved).containsEntry("checkStatus", "一致").containsEntry("progressStatus", "已解决")
                .containsEntry("diffAmount", "0.00").containsEntry("open", false);
        Map<String, Object> detail = detailOfKey(fin, keyOf(resolved), "project=" + CODE);
        assertThat(listOf(detail.get("snapshots"))).hasSize(1);
        assertThat(listOf(detail.get("events"))).extracting(e -> e.get("note"))
                .contains("结算录入尾差，已核对", "尾差属实可接受");
        assertThat(listOf(detail.get("timeline"))).extracting(t -> t.get("kind"))
                .contains("CONFIRM_SNAPSHOT", "STATUS_CHANGE");
    }

    private void assertReopened(String fin, String biz, Long periodId) {
        savePeriodQty(biz, CODE, "2026-11", "2026-11-01", "2026-11-07", 100.01, periodId,
                "商务再次更正结算");
        Map<String, Object> reopened = exceptionRow(fin, "project=" + CODE,
                "INVOICE_DIFF", "EX-DIFF-1");
        assertThat(reopened).containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "待处理")
                .containsEntry("diffAmount", "0.02").containsEntry("open", true)
                .containsEntry("confirmedBy", "");
        Map<String, Object> detail = detailOfKey(fin, keyOf(reopened), "project=" + CODE);
        assertThat(listOf(detail.get("snapshots"))).hasSize(1);
        assertThat(listOf(detail.get("events"))).extracting(e -> e.get("eventType"))
                .contains("CREATED", "RECHECK", "EXPLAIN", "CONFIRM");
        assertThat(exceptionRows(fin, "project=" + CODE + "&onlyOpen=true"))
                .extracting(r -> r.get("category")).contains("INVOICE_DIFF");
    }
}
