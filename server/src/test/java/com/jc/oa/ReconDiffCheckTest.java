package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 逐票结算开票差异核对与对账确认快照验收 (reconcile ticket 07 / T14 / T15 / P05):
 * 逐票零容差、方向相反差异不抵销、未关联差额留空、收付款与确认不改账、说明→财务确认→快照留痕、
 * 依据变更自动重核（仍有差异回到待处理且旧快照可查、更正至一致转已解决）、分以下尾数不产生异常。
 */
@SuppressWarnings("unchecked")
class ReconDiffCheckTest extends ReconDiffTestSupport {

    private static final String CODE14 = "PRJ-RCN-14";
    private static final String CODE15 = "PRJ-RCN-15";
    private static final String CODE_P05 = "PRJ-RCN-P05";

    @Test
    void t14PerInvoiceDiffZeroToleranceNoOffsetUnlinkedBlankAndMatchedNoException() {
        reconProject(9102, CODE14, "逐票差异项目", 9101L, BIZ_NICK_ROLE, BIZ_NICK_ROLE);
        Long pA = savePeriodQty(cookie, CODE14, "2026-11", "2026-11-01", "2026-11-07", 100);
        Long pB = savePeriodQty(cookie, CODE14, "2026-10", "2026-10-08", "2026-10-14", 100);
        Long pD = savePeriodQty(cookie, CODE14, "2026-09", "2026-09-15", "2026-09-21", 200);
        String idA = launchId("RCN-T14-A", "99.99");
        String idB = launchId("RCN-T14-B", "100.01");
        String idC = launchId("RCN-T14-C", "50.00");
        String idD = launchId("RCN-T14-D", "200.00");
        assertUnlinkedState(idA, idC);
        assertLinkedDiffs(idA, idB, pA, pB);
        assertMatchedNoException(idD, pD);
        assertT14Filters();
    }

    private String launchId(String invoiceNo, String amount) {
        Map<String, Object> inv = launchInvoice(cookie, 9101L, CODE14, invoiceNo, "2026-12-05",
                amount, null);
        return String.valueOf(inv.get("id"));
    }

    private void assertUnlinkedState(String idA, String idC) {
        assertThat(diffRow(cookie, idA)).containsEntry("checkStatus", "待关联结算")
                .containsEntry("progressStatus", "待办").containsEntry("diffAmount", "")
                .containsEntry("diffSide", "").containsEntry("linkedAmount", "0.00")
                .containsEntry("invoiceAmount", "99.99");
        assertThat(diffRow(cookie, idC)).containsEntry("checkStatus", "待关联结算")
                .containsEntry("progressStatus", "待办").containsEntry("diffAmount", "");
    }

    private void assertLinkedDiffs(String idA, String idB, Long pA, Long pB) {
        assertThat(linkInvoice(cookie, idA, List.of(String.valueOf(pA)))).contains("\"code\":\"OK\"");
        Map<String, Object> diffA = diffRow(cookie, idA);
        assertThat(diffA).containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "待处理")
                .containsEntry("diffAmount", "0.01").containsEntry("diffSide", "结算较高")
                .containsEntry("linkedAmount", "100.00").containsEntry("invoiceAmount", "99.99");
        assertThat((List<Object>) diffA.get("linkedSettleIds")).containsExactly(String.valueOf(pA));
        assertThat(diffA).containsEntry("invoiceNo", "RCN-T14-A").containsEntry("issuedOn", "2026-12-05")
                .containsEntry("proj", CODE14).containsEntry("projectName", "逐票差异项目");
        assertThat(linkInvoice(cookie, idB, List.of(String.valueOf(pB)))).contains("\"code\":\"OK\"");
        assertThat(diffRow(cookie, idB)).containsEntry("checkStatus", "待确认")
                .containsEntry("progressStatus", "待处理").containsEntry("diffAmount", "-0.01")
                .containsEntry("diffSide", "开票较高");
    }

    private void assertMatchedNoException(String idD, Long pD) {
        assertThat(linkInvoice(cookie, idD, List.of(String.valueOf(pD)))).contains("\"code\":\"OK\"");
        Map<String, Object> diffD = diffRow(cookie, idD);
        assertThat(diffD).containsEntry("checkStatus", "一致").containsEntry("progressStatus", "")
                .containsEntry("diffAmount", "0.00").containsEntry("diffSide", "一致");
        assertThat((List<Object>) diffD.get("snapshots")).isEmpty();
    }

    private void assertT14Filters() {
        List<Map<String, Object>> all = diffRows(cookie, "project=" + CODE14);
        assertThat(all).hasSize(4);
        assertThat(all.stream().filter(r -> "待确认".equals(r.get("checkStatus")))
                .map(r -> r.get("diffAmount"))).containsExactlyInAnyOrder("0.01", "-0.01");
        assertThat(diffRows(cookie, "project=" + CODE14 + "&checkStatus=待确认")).hasSize(2);
        assertThat(diffRows(cookie, "project=" + CODE14 + "&progressStatus=待处理")).hasSize(2);
        assertThat(diffRows(cookie, "project=" + CODE14 + "&checkStatus=待关联结算")).singleElement()
                .extracting(r -> r.get("invoiceNo")).isEqualTo("RCN-T14-C");
        assertThat(diffRows(cookie, "project=" + CODE14 + "&checkStatus=一致")).singleElement()
                .extracting(r -> r.get("invoiceNo")).isEqualTo("RCN-T14-D");
    }

    @Test
    void p05SubCentTailNotFlaggedWhileOneCentDifferenceRecorded() {
        fixtureProject(9105, CODE_P05, "分尾数项目");
        insertReconCustomer(9105L, "分尾数客户");
        jdbc.update("update prj_project set customer_id = ? where id = ?", 9105L, 9105);
        insertCustomerCombo(9105, "内容审核", "条", "标注", "1.0050", "Q-01", "");
        String key = pricingKey("9201", "内容审核", "条", "Q-01", "");
        String saved = savePeriod(cookie, CODE_P05, "2026-11", "2026-11-01", "2026-11-07",
                List.of(Map.of("pricingKey", key, "qty", 1)));
        assertThat(code(saved)).isEqualTo("OK");
        Long periodId = idOf(periodsOf(dataOf(saved)).get(0));
        assertThat(periodOfQty(dataOf(saved), "2026-11-01")).containsEntry("amount", "1.01");
        Map<String, Object> inv = launchInvoice(cookie, 9105L, CODE_P05, "RCN-P05", "2026-12-02",
                "1.01", null);
        String invId = String.valueOf(inv.get("id"));
        assertThat(linkInvoice(cookie, invId, List.of(String.valueOf(periodId)))).contains("\"code\":\"OK\"");
        assertThat(diffRow(cookie, invId)).containsEntry("checkStatus", "一致")
                .containsEntry("diffAmount", "0.00").containsEntry("progressStatus", "");
        assertThat(updateInvoice(cookie, Map.of("id", invId, "amount", "1.00",
                "reason", "票面更正"))).contains("\"code\":\"OK\"");
        assertThat(diffRow(cookie, invId)).containsEntry("checkStatus", "待确认")
                .containsEntry("progressStatus", "待处理").containsEntry("diffAmount", "0.01");
    }

    @Test
    void t15ReceiptKeepsDiffExplainConfirmSnapshotThenCorrectionRechecksAndResolves() {
        reconProject(9104, CODE15, "确认快照项目", 9103L, BIZ_NICK_ROLE, BIZ_NICK_ROLE);
        Long periodId = savePeriodQty(cookie, CODE15, "2026-11", "2026-11-01", "2026-11-07", 100000);
        String biz = reconRole("rcn_biz15", BIZ_NICK_ROLE, "rcn_biz15_rl", "business", 1,
                BUSINESS_ROLE_POINTS);
        String fin = reconRole("rcn_fin15", FIN_NICK_ROLE, "rcn_fin15_rl", "finance", 1,
                FINANCE_ROLE_POINTS);
        Map<String, Object> inv = launchInvoice(cookie, 9103L, CODE15, "RCN-T15", "2026-12-05",
                "99980.00", List.of(String.valueOf(periodId)));
        String invId = String.valueOf(inv.get("id"));
        int basis1 = assertT15OpenDiffAndReceipt(invId);
        assertT15ExplainAndConfirm(invId, basis1, periodId, biz, fin);
        assertT15RecheckAndResolve(invId, periodId, biz);
    }

    private int assertT15OpenDiffAndReceipt(String invId) {
        String arCode = jdbc.queryForObject("select code from fin_receivable where invoice_id = ?::bigint",
                String.class, invId);
        Map<String, Object> first = diffRow(cookie, invId);
        assertThat(first).containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "待处理")
                .containsEntry("diffAmount", "20.00").containsEntry("diffSide", "结算较高")
                .containsEntry("invoiceAmount", "99980.00").containsEntry("linkedAmount", "100000.00");
        assertThat(((Number) first.get("basisVersion")).intValue()).isEqualTo(1);
        assertThat(confirmPay(cookie, arCode, "2026-12-10")).contains("\"code\":\"OK\"");
        assertThat(countRows("select status from fin_receivable where code = ?", arCode)).isEqualTo(2);
        assertThat(diffRow(cookie, invId)).containsEntry("checkStatus", "待确认")
                .containsEntry("progressStatus", "待处理").containsEntry("diffAmount", "20.00");
        return 1;
    }

    private void assertT15ExplainAndConfirm(String invId, int basis1, Long periodId, String biz,
            String fin) {
        String explained = explain(biz, invId, "客户尾差，已与客户核对");
        assertThat(code(explained)).as(explained).isEqualTo("OK");
        Map<String, Object> mid = JsonPath.parse(explained).read("$.data");
        assertThat(mid).containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "处理中")
                .containsEntry("explanation", "客户尾差，已与客户核对")
                .containsEntry("explainedBy", BIZ_NICK_ROLE).containsEntry("diffAmount", "20.00");
        assertThat(String.valueOf(mid.get("explainedAt"))).isNotBlank();
        String confirmed = confirmDiff(fin, invId, basis1, "按票面确认 20 元差异", "接受差异");
        assertThat(code(confirmed)).as(confirmed).isEqualTo("OK");
        Map<String, Object> after = JsonPath.parse(confirmed).read("$.data");
        assertThat(after).containsEntry("checkStatus", "已确认").containsEntry("progressStatus", "已确认")
                .containsEntry("confirmedBy", FIN_NICK_ROLE)
                .containsEntry("confirmedReason", "按票面确认 20 元差异")
                .containsEntry("confirmedConclusion", "接受差异").containsEntry("confirmedDiff", "20.00");
        assertSnapshot(after, invId, periodId, "20.00");
        assertBooksUnchanged(invId, periodId);
    }

    private void assertBooksUnchanged(String invId, Long periodId) {
        assertThat(jdbc.queryForObject("select amount_incl::text from fin_invoice where id = ?::bigint",
                String.class, invId)).isEqualTo("99980.00");
        assertThat(jdbc.queryForObject("select amount_total::text from settle_customer where id = ?",
                String.class, periodId)).isEqualTo("100000.00");
        String arCode = jdbc.queryForObject("select code from fin_receivable where invoice_id = ?::bigint",
                String.class, invId);
        assertThat(countRows("select status from fin_receivable where code = ?", arCode)).isEqualTo(2);
        assertThat(countRows("select count(*) from fin_receivable_receipt where receivable_code = ?",
                arCode)).isEqualTo(1);
    }

    private void assertT15RecheckAndResolve(String invId, Long periodId, String biz) {
        savePeriodQty(biz, CODE15, "2026-11", "2026-11-01", "2026-11-07", 101980, periodId,
                "客户复核后调整结算");
        Map<String, Object> rechecked = diffRow(biz, invId);
        assertThat(rechecked).containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "待处理")
                .containsEntry("diffAmount", "2000.00").containsEntry("linkedAmount", "101980.00")
                .containsEntry("explanation", "").containsEntry("confirmedBy", "")
                .containsEntry("confirmedDiff", "");
        assertThat(((Number) rechecked.get("basisVersion")).intValue()).isEqualTo(2);
        assertThat((List<Map<String, Object>>) rechecked.get("snapshots")).singleElement()
                .satisfies(s -> assertThat(s).containsEntry("diff", "20.00")
                        .containsEntry("conclusion", "接受差异"));
        assertThat((List<Map<String, Object>>) rechecked.get("events")).extracting(e -> e.get("note"))
                .contains("客户尾差，已与客户核对", "按票面确认 20 元差异");
        assertT15Timeline();
        savePeriodQty(biz, CODE15, "2026-11", "2026-11-01", "2026-11-07", 99980, periodId,
                "商务再次更正至一致");
        Map<String, Object> resolved = diffRow(biz, invId);
        assertThat(resolved).containsEntry("checkStatus", "一致").containsEntry("progressStatus", "已解决")
                .containsEntry("diffAmount", "0.00").containsEntry("diffSide", "一致");
        assertThat((List<Map<String, Object>>) resolved.get("snapshots")).singleElement()
                .satisfies(s -> assertThat(s).containsEntry("diff", "20.00"));
    }

    private void assertT15Timeline() {
        List<Map<String, Object>> timeline = timelineRows(cookie, "docType=reconcile_diff&doc=RCN-T15");
        Map<String, Object> snapRow = timeline.stream()
                .filter(r -> "CONFIRM_SNAPSHOT".equals(r.get("kind"))).findFirst().orElseThrow();
        assertThat(JsonPath.parse(snapRow).read("$.snapshot.diff", String.class)).isEqualTo("20.00");
        assertThat(JsonPath.parse(snapRow).read("$.snapshot.documents[0].docCode", String.class))
                .isEqualTo("RCN-T15");
    }

    private void assertSnapshot(Map<String, Object> row, String invId, Long periodId, String diff) {
        List<Map<String, Object>> snapshots = (List<Map<String, Object>>) row.get("snapshots");
        assertThat(snapshots).hasSize(1);
        Map<String, Object> snap = snapshots.get(0);
        assertThat(snap).containsEntry("diff", diff).containsEntry("ruleVersion", "RECON_DIFF_V1")
                .containsEntry("confirmedBy", FIN_NICK_ROLE)
                .containsEntry("reason", "按票面确认 20 元差异")
                .containsEntry("conclusion", "接受差异");
        assertThat(String.valueOf(snap.get("confirmedAt"))).isNotBlank();
        assertThat(snap.get("relations")).isNotNull();
        assertThat(snap.get("basis")).isNotNull();
        List<Map<String, Object>> docs = (List<Map<String, Object>>) snap.get("documents");
        Map<String, Object> invDoc = docs.stream().filter(d -> "sales_invoice".equals(d.get("docType")))
                .findFirst().orElseThrow();
        assertThat(invDoc).containsEntry("docId", invId).containsEntry("docCode", "RCN-T15")
                .containsEntry("docVersion", 1);
        Map<String, Object> settleDoc = docs.stream()
                .filter(d -> "customer_settlement".equals(d.get("docType"))).findFirst().orElseThrow();
        assertThat(settleDoc).containsEntry("docId", String.valueOf(periodId))
                .containsEntry("docCode", "CS-" + periodId).containsEntry("docVersion", 1);
        List<Map<String, Object>> amounts = (List<Map<String, Object>>) snap.get("amounts");
        assertThat(amounts).extracting(a -> a.get("field"))
                .containsExactly("invoiceAmount", "linkedAmount", "diffAmount");
        assertThat(amounts).extracting(a -> a.get("value"))
                .containsExactly("99980.00", "100000.00", diff);
    }
}
