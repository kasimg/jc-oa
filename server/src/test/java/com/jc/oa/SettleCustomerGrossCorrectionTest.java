package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户结算含税总额更正验收 (operating-accounts ticket 01):
 * 金额/归属月更正必填原因并留前后值/操作人/时间; 仅计有效版本; 旧月新月应收同步;
 * 关联结算开票差异重新核对, 历史销项发票与应收单回款不被改写。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety") class SettleCustomerGrossCorrectionTest extends SettleCustomerFinanceTestSupport {

    private static final String CODE = "PRJ-OA-T01-GCORR";
    private static final String FIN_USER = "oa_t01_gcorr_fin";

    @Test
    void correctingGrossAmountAndMonthTracesRechecksDiffAndKeepsInvoiceReceipt() {
        reconProject(9102, CODE, "总额更正项目", 9101L, BIZ_NICK, BIZ_NICK);
        String fin = financeSession(FIN_USER, FIN_GRANTED_NICK, "oa_t01_gcorr_fin_rl", FIN_POINTS);
        grantFinance(9102, FIN_USER, FIN_GRANTED_NICK);
        Long periodId = saveGross(fin, "400000");
        String invId = launchAndConfirm(fin, periodId);
        Map<String, String> invoiceBefore = invoiceFacts(invId);
        Map<String, String> receiptBefore = receiptFacts(invId);
        assertCorrectionRequiresReason(fin, periodId);
        assertAmountCorrectionRechecks(fin, periodId, invId);
        assertMonthCorrectionMovesReceivable(fin, periodId, invId);
        assertThat(invoiceFacts(invId)).isEqualTo(invoiceBefore);
        assertThat(receiptFacts(invId)).isEqualTo(receiptBefore);
    }

    private Long saveGross(String session, String grossTotal) {
        String body = postAs(session, SAVE_URL, grossBody(CODE, "2026-11", "2026-11-08",
                "2026-11-30", grossTotal, lineOf(999), null, null));
        assertThat(code(body)).as(body).isEqualTo("OK");
        return idOf(periodByStart(periodsOf(dataOf(body)), "2026-11-08"));
    }

    private String launchAndConfirm(String fin, Long periodId) {
        Map<String, Object> inv = launchInvoice(cookie, 9101L, CODE, "OA-T01-GCORR-INV",
                "2026-12-05", "399980.00", List.of(String.valueOf(periodId)));
        String invId = String.valueOf(inv.get("id"));
        String arCode = jdbc.queryForObject("select code from fin_receivable where invoice_id = ?::bigint",
                String.class, invId);
        assertThat(confirmPay(cookie, arCode, "2026-12-10")).contains("\"code\":\"OK\"");
        Map<String, Object> diff = diffRow(cookie, invId);
        assertThat(diff).containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "待处理")
                .containsEntry("diffAmount", "20.00").containsEntry("linkedAmount", "400000.00");
        int basis = ((Number) diff.get("basisVersion")).intValue();
        String confirmed = confirmDiff(fin, invId, basis, "按票面确认 20 元差异", "接受差异");
        assertThat(code(confirmed)).as(confirmed).isEqualTo("OK");
        assertThat(diffRow(cookie, invId)).containsEntry("checkStatus", "已确认");
        return invId;
    }

    private void assertCorrectionRequiresReason(String fin, Long periodId) {
        String noReason = postAs(fin, SAVE_URL, grossBody(CODE, "2026-11", "2026-11-08",
                "2026-11-30", "380000", lineOf(1), periodId, null));
        assertThat(code(noReason)).isEqualTo("STL-0054");
        assertThat(jdbc.queryForObject("select amount_total::text from settle_customer where id = ?",
                String.class, periodId)).isEqualTo("400000.00");
    }

    private void assertAmountCorrectionRechecks(String fin, Long periodId, String invId) {
        String corrected = postAs(fin, SAVE_URL, grossBody(CODE, "2026-11", "2026-11-08",
                "2026-11-30", "380000", lineOf(1), periodId, "客户复核后调整总额"));
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        Map<String, Object> view = dataOf(corrected);
        assertThat(view).containsEntry("total", "380000.00").containsEntry("month", "2026-11");
        assertThat(periodByStart(periodsOf(view), "2026-11-08")).containsEntry("mode", "gross")
                .containsEntry("amount", "380000.00").containsEntry("version", 2);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where project_id = 9102 "
                + "and deleted = false", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false", Integer.class, periodId)).isZero();
        assertThat(ledgerRow(cookie, CODE, "2026-11")).containsEntry("projectReceivable", "380000.00");
        Map<String, Object> trail = timelineRows(cookie, "project=" + CODE + "&doc=CS-" + periodId)
                .stream().filter(r -> "CORRECT".equals(r.get("action"))).findFirst().orElseThrow();
        assertThat(trail).containsEntry("reason", "客户复核后调整总额").containsEntry("docVersion", 2)
                .containsEntry("actorName", FIN_GRANTED_NICK);
        assertThat(String.valueOf(trail.get("operatedAt"))).isNotBlank();
        assertThat(changesOf(trail).get("amount"))
                .containsEntry("before", "400000.00").containsEntry("after", "380000.00");
        Map<String, Object> rechecked = diffRow(cookie, invId);
        assertThat(rechecked).containsEntry("checkStatus", "待确认").containsEntry("progressStatus", "待处理")
                .containsEntry("diffAmount", "-19980.00").containsEntry("linkedAmount", "380000.00")
                .containsEntry("confirmedBy", "").containsEntry("explanation", "");
        assertThat(((Number) rechecked.get("basisVersion")).intValue()).isEqualTo(2);
        assertThat((List<Map<String, Object>>) rechecked.get("snapshots")).singleElement()
                .satisfies(s -> assertThat(s).containsEntry("diff", "20.00"));
        assertLinkedAmountSynced(invId);
    }

    private void assertLinkedAmountSynced(String invId) {
        assertThat(jdbc.queryForObject("select link_amount::text from fin_invoice_settle_link "
                + "where invoice_id = ?::bigint and deleted = false", String.class, invId))
                .isEqualTo("380000.00");
        Map<String, Object> inv = ((List<Map<String, Object>>) rows("invoices")).stream()
                .filter(r -> invId.equals(String.valueOf(r.get("id")))).findFirst().orElseThrow();
        assertThat(inv).containsEntry("linkedAmount", "380000.00");
        assertLinkPair(inv, "380000.00");
        Map<String, Object> detail = ((List<Map<String, Object>>) JsonPath.parse(getAs(cookie,
                "/api/reconcileLedgerDetail?project=" + CODE + "&month=2026-12"))
                .read("$.data.rows", List.class)).get(0);
        Map<String, Object> item = ((List<Map<String, Object>>) ((Map<String, Object>) detail.get("invoices"))
                .get("items")).stream().filter(r -> invId.equals(String.valueOf(r.get("id"))))
                .findFirst().orElseThrow();
        assertThat(item).containsEntry("linkedAmount", "380000.00");
        assertLinkPair(item, "380000.00");
        Map<String, Object> summary = JsonPath.parse(getAs(cookie,
                "/api/reconcileEntitySummary?month=2026-12&project=" + CODE)).read("$.data.rows");
        List<Map<String, Object>> entities = (List<Map<String, Object>>) summary.get("byInvoicingEntity");
        assertThat(entities).singleElement()
                .satisfies(e -> assertThat(e).containsEntry("linkedAmount", "380000.00"));
    }

    private static void assertLinkPair(Map<String, Object> parent, String amount) {
        List<Map<String, Object>> links = (List<Map<String, Object>>) parent.get("links");
        assertThat(links).singleElement().satisfies(l -> assertThat(l)
                .containsEntry("linkAmount", amount).containsEntry("settleAmount", amount));
    }

    private void assertMonthCorrectionMovesReceivable(String fin, Long periodId, String invId) {
        String moved = postAs(fin, SAVE_URL, grossBody(CODE, "2026-12", "2026-11-08",
                "2026-11-30", null, null, periodId, "改归 12 月"));
        assertThat(code(moved)).as(moved).isEqualTo("OK");
        assertThat(dataOf(moved)).containsEntry("month", "2026-12").containsEntry("total", "380000.00");
        Map<String, Object> nov = monthView(fin, CODE, "2026-11");
        assertThat(nov).containsEntry("total", "0.00").containsEntry("exists", false);
        assertThat(periodsOf(nov)).isEmpty();
        assertThat(monthView(fin, CODE, "2026-12")).containsEntry("total", "380000.00")
                .containsEntry("exists", true);
        List<Map<String, Object>> novRows = JsonPath.parse(getAs(cookie,
                "/api/reconcileLedger?month=2026-11&project=" + CODE)).read("$.data.rows", List.class);
        assertThat(novRows).noneMatch(row -> CODE.equals(row.get("proj")));
        assertThat(ledgerRow(cookie, CODE, "2026-12")).containsEntry("projectReceivable", "380000.00");
        assertThat(jdbc.queryForObject("select period || '|' || version from settle_customer "
                + "where id = ?", String.class, periodId)).isEqualTo("2026-12|3");
        Map<String, Object> trail = timelineRows(cookie, "project=" + CODE + "&doc=CS-" + periodId)
                .stream().filter(r -> "CORRECT".equals(r.get("action"))).findFirst().orElseThrow();
        assertThat(changesOf(trail).get("attribution_month"))
                .containsEntry("before", "2026-11").containsEntry("after", "2026-12");
        Map<String, Object> rechecked = diffRow(cookie, invId);
        assertThat(((Number) rechecked.get("basisVersion")).intValue()).isEqualTo(3);
        assertThat(rechecked).containsEntry("checkStatus", "待确认").containsEntry("diffAmount", "-19980.00");
    }

    private Map<String, String> invoiceFacts(String invId) {
        Map<String, Object> row = jdbc.queryForMap("select issued_on::text as issued_on, "
                + "amount_incl::text as amount_incl from fin_invoice where id = ?::bigint", invId);
        return Map.of("issued_on", String.valueOf(row.get("issued_on")),
                "amount_incl", String.valueOf(row.get("amount_incl")));
    }

    private Map<String, String> receiptFacts(String invId) {
        Map<String, Object> row = jdbc.queryForMap("""
                select count(*)::text as cnt, max(r.received_on)::text as received_on,
                       max(r.amount)::text as amount, max(a.status)::text as ar_status
                from fin_receivable_receipt r
                join fin_receivable a on a.code = r.receivable_code
                where a.invoice_id = ?::bigint
                """, invId);
        return Map.of("cnt", String.valueOf(row.get("cnt")),
                "received_on", String.valueOf(row.get("received_on")),
                "amount", String.valueOf(row.get("amount")),
                "ar_status", String.valueOf(row.get("ar_status")));
    }
}
