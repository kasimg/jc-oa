package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 存量同月多笔已关联发票逐笔更正验收 (ticket 07): 仅更正其中一笔只同步对应关联额并重检差异,
 * 变化后的差异需重新确认; 其他记录、票面金额、实际回款不变, 不开放拆票.
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class SettleCustomerLegacyInvoiceCorrectionTest extends SettleCustomerCorrectionTestSupport {

    private static final String CODE = "PRJ-CORR-LEGACY";
    private static final String NAME = "存量多笔发票项目";
    private static final String FIN_USER = "corr_legacy_fin";

    @Test
    void correctingOneLegacyRecordSyncsItsInvoiceLinkAndRechecksDiffOnly() {
        long[] ids = seedLegacyPair();
        long id1 = ids[0];
        long id2 = ids[1];
        String biz = bizCookie();
        String fin = financeSession(FIN_USER, FIN_GRANTED_NICK, "corr_legacy_fin_rl", FIN_POINTS);
        grantFinance(9102, FIN_USER, FIN_GRANTED_NICK);
        String invId = launchAndConfirmInvoice(fin, id1);
        int basisBefore = ((Number) diffRow(cookie, invId).get("basisVersion")).intValue();
        Map<String, String> invoiceBefore = invoiceFacts(invId);
        Map<String, String> receiptBefore = receiptFacts(invId);
        String otherBefore = headerSnapshot(id2);
        String corrected = savePeriod(biz, CODE, "2026-11", "2026-11-01", "2026-11-07",
                lineOf(125), id1, null, "第一笔补录");
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        assertCorrectedView(dataOf(corrected), id1, id2, otherBefore);
        assertInvoiceRecheck(invId, id1, id2, basisBefore, invoiceBefore, receiptBefore);
    }

    private long[] seedLegacyPair() {
        reconProject(9102, CODE, NAME, 9101L, BIZ_NICK, BIZ_NICK);
        long combo = jdbc.queryForObject("select id from prj_pricing where project_id = 9102 "
                + "and supplier_id is null and deleted = false limit 1", Long.class);
        String pk = pricingKey("9201", "内容审核", "条", "Q-01", "");
        long id1 = insertLegacyOneLine(9102, combo, pk, "2026-11", "2026-11-01", "2026-11-07",
                "100", "100", "2026-11-01 09:00");
        long id2 = insertLegacyOneLine(9102, combo, pk, "2026-11", "2026-11-08", "2026-11-14",
                "120", "120", "2026-11-02 10:00");
        return new long[] {id1, id2};
    }

    private String launchAndConfirmInvoice(String fin, long periodId) {
        Map<String, Object> inv = launchInvoice(cookie, 9101L, CODE, "CORR-LEG-INV",
                "2026-12-05", "90.00", List.of(String.valueOf(periodId)));
        String invId = String.valueOf(inv.get("id"));
        String arCode = jdbc.queryForObject("select code from fin_receivable where invoice_id = ?::bigint",
                String.class, invId);
        assertThat(confirmPay(cookie, arCode, "2026-12-10")).contains("\"code\":\"OK\"");
        Map<String, Object> diff = diffRow(cookie, invId);
        assertThat(diff).containsEntry("diffAmount", "10.00").containsEntry("linkedAmount", "100.00");
        int basis = ((Number) diff.get("basisVersion")).intValue();
        assertThat(code(confirmDiff(fin, invId, basis, "按票面确认 10 元差异", "接受差异")))
                .isEqualTo("OK");
        assertThat(diffRow(cookie, invId)).containsEntry("checkStatus", "已确认");
        return invId;
    }

    private String headerSnapshot(long id) {
        return jdbc.queryForObject("select version || '|' || amount_total::text || '|' "
                + "|| start_on || '|' || end_on from settle_customer where id = ?", String.class, id);
    }

    private void assertCorrectedView(Map<String, Object> view, long id1, long id2, String otherBefore) {
        assertThat(view).containsEntry("total", "245.00");
        assertThat(periodsOf(view)).hasSize(2);
        Map<String, Object> p1 = periodByStart(periodsOf(view), "2026-11-01");
        assertThat(p1).containsEntry("id", String.valueOf(id1)).containsEntry("amount", "125.00")
                .containsEntry("version", 2);
        assertThat(periodLinesOf(p1)).singleElement()
                .satisfies(l -> assertThat(l).containsEntry("qty", "125"));
        assertThat(periodByStart(periodsOf(view), "2026-11-08"))
                .containsEntry("id", String.valueOf(id2)).containsEntry("amount", "120.00")
                .containsEntry("version", 1);
        assertThat(headerSnapshot(id2)).isEqualTo(otherBefore);
        assertThat(jdbc.queryForObject("select qty::text from settle_customer_line where customer_id = ? "
                + "and deleted = false", String.class, id2)).isEqualTo("120.0000");
        assertThat(jdbc.queryForObject("select count(*) from biz_trail_record where doc_type = "
                + "'customer_settlement' and doc_id = ? and action = 'CORRECT'", Integer.class, id2))
                .isZero();
        Map<String, Object> correct = historyEntry(historyOf(p1), "CORRECT");
        assertThat(correct).containsEntry("reason", "第一笔补录").containsEntry("actorName", BIZ_NICK);
        assertThat(changeOf(correct, "amount"))
                .containsEntry("before", "100.00").containsEntry("after", "125.00");
    }

    private void assertInvoiceRecheck(String invId, long id1, long id2, int basisBefore,
            Map<String, String> invoiceBefore, Map<String, String> receiptBefore) {
        assertThat(jdbc.queryForObject("select link_amount::text from fin_invoice_settle_link "
                + "where settle_customer_id = ? and deleted = false", String.class, id1))
                .isEqualTo("125.00");
        assertThat(jdbc.queryForObject("select count(*) from fin_invoice_settle_link "
                + "where settle_customer_id = ? and deleted = false", Integer.class, id2)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from fin_invoice_settle_link "
                + "where invoice_id = ?::bigint and deleted = false", Integer.class, invId)).isEqualTo(1);
        assertThat(invoiceFacts(invId)).isEqualTo(invoiceBefore);
        assertThat(receiptFacts(invId)).isEqualTo(receiptBefore);
        Map<String, Object> rechecked = diffRow(cookie, invId);
        assertThat(rechecked).containsEntry("checkStatus", "待确认")
                .containsEntry("progressStatus", "待处理")
                .containsEntry("diffAmount", "35.00").containsEntry("linkedAmount", "125.00")
                .containsEntry("confirmedBy", "").containsEntry("explanation", "");
        assertThat(((Number) rechecked.get("basisVersion")).intValue()).isGreaterThan(basisBefore);
        assertThat((List<Map<String, Object>>) rechecked.get("snapshots")).singleElement()
                .satisfies(s -> assertThat(s).containsEntry("diff", "10.00"));
    }

    @Test
    void movingOneLegacyRecordReducesSourceMonthAndKeepsOtherRecordAndInvoice() {
        long[] ids = seedLegacyPair();
        long id1 = ids[0];
        long id2 = ids[1];
        String biz = bizCookie();
        launchInvoice(cookie, 9101L, CODE, "CORR-LEG-MOVE-INV", "2026-12-05", "100.00",
                List.of(String.valueOf(id1)));
        String moved = movePeriod(biz, CODE, id1, "2026-10", "存量第一笔迁月");
        assertThat(code(moved)).as(moved).isEqualTo("OK");
        assertThat(dataOf(moved)).containsEntry("month", "2026-10").containsEntry("total", "100.00");
        Map<String, Object> target = periodByStart(periodsOf(dataOf(moved)), "2026-11-01");
        assertThat(target).containsEntry("id", String.valueOf(id1)).containsEntry("version", 2)
                .containsEntry("startOn", "2026-11-01").containsEntry("endOn", "2026-11-07");
        Map<String, Object> source = monthView(biz, CODE, "2026-11");
        assertThat(source).containsEntry("exists", true).containsEntry("total", "120.00");
        assertThat(periodsOf(source)).singleElement()
                .satisfies(p -> assertThat(p).containsEntry("id", String.valueOf(id2))
                        .containsEntry("version", 1));
        assertThat(jdbc.queryForObject("select count(*) from fin_invoice_settle_link "
                + "where settle_customer_id = ? and deleted = false", Integer.class, id1)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from fin_invoice_settle_link "
                + "where settle_customer_id = ? and deleted = false", Integer.class, id2)).isZero();
        assertThat(ledgerRow(cookie, CODE, "2026-11")).containsEntry("projectReceivable", "120.00");
        assertThat(ledgerRow(cookie, CODE, "2026-10")).containsEntry("projectReceivable", "100.00");

        String occupied = movePeriod(biz, CODE, id2, "2026-10", "迁入已有月");
        assertThat(code(occupied)).isEqualTo("STL-0063");
        assertThat(message(occupied)).contains("#" + id1).contains("2026-10").contains("更正原记录");
        assertThat(jdbc.queryForObject("select period || '|' || version || '|' || amount_total::text "
                + "from settle_customer where id = ?", String.class, id2)).isEqualTo("2026-11|1|120.00");
        assertThat(monthView(biz, CODE, "2026-11")).containsEntry("total", "120.00");
        assertThat(monthView(biz, CODE, "2026-10")).containsEntry("total", "100.00");
    }
}
