package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 历史结算调整归属月验收 (ticket 07): 迁至空月保留原实际期间/明细/结算说明/创建人/创建时间及发票关系,
 * 原月扣减目标月增加, 应收/经营汇总/对账同步; 目标月已录/过期版本/缺原因/越权一律拒绝且原记录不变.
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class SettleCustomerMonthMoveTest extends SettleCustomerCorrectionTestSupport {

    private static final String CODE = "PRJ-CORR-MOVE";
    private static final String NAME = "迁月验收项目";
    private static final String FIN_USER = "corr_move_fin";

    @Test
    void moveMonthPreservesPeriodRemarkCreatorLinesAndUpdatesSummariesAndInvoice() {
        reconProject(9102, CODE, NAME, 9101L, BIZ_NICK, BIZ_NICK);
        String biz = bizCookie();
        String fin = financeSession(FIN_USER, FIN_GRANTED_NICK, "corr_move_fin_rl", FIN_POINTS);
        grantFinance(9102, FIN_USER, FIN_GRANTED_NICK);
        String saved = saveDetailWithRemark(biz, CODE, "2026-11", "2026-11-01", "2026-11-07",
                lineOf(100), null, null, "首期验收标注");
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> before = periodByStart(periodsOf(dataOf(saved)), "2026-11-01");
        Long id = idOf(before);
        assertCreateHistory(before);
        String invId = launchAndConfirmLinkedInvoice(fin, id);
        Map<String, String> invoiceBefore = invoiceFacts(invId);
        Map<String, String> receiptBefore = receiptFacts(invId);
        int basisBefore = ((Number) diffRow(cookie, invId).get("basisVersion")).intValue();
        String moved = movePeriod(fin, CODE, id, "2026-12", "误录11月，调整归属月");
        assertThat(code(moved)).as(moved).isEqualTo("OK");
        assertMovedPeriod(dataOf(moved), before, id);
        assertMonthsAndSummaries(biz, fin);
        assertInvoiceAfterMove(invId, id, basisBefore, invoiceBefore, receiptBefore);
    }

    private void assertCreateHistory(Map<String, Object> before) {
        assertThat(before).containsEntry("remark", "首期验收标注")
                .containsEntry("createdByName", BIZ_NICK);
        assertThat(String.valueOf(before.get("createdAt"))).isNotBlank();
        Map<String, Object> createHistory = historyEntry(historyOf(before), "CREATE");
        assertThat(createHistory).containsEntry("actorName", BIZ_NICK)
                .containsEntry("reason", "新建客户结算期");
        assertThat(String.valueOf(createHistory.get("operatedAt"))).isNotBlank();
    }

    private void assertMovedPeriod(Map<String, Object> view, Map<String, Object> before, Long id) {
        assertThat(view).containsEntry("month", "2026-12").containsEntry("total", "100.00")
                .containsEntry("exists", true);
        Map<String, Object> after = periodByStart(periodsOf(view), "2026-11-01");
        assertThat(after).containsEntry("id", String.valueOf(id))
                .containsEntry("attributionMonth", "2026-12")
                .containsEntry("startOn", "2026-11-01").containsEntry("endOn", "2026-11-07")
                .containsEntry("remark", "首期验收标注")
                .containsEntry("createdByName", BIZ_NICK)
                .containsEntry("createdAt", before.get("createdAt"))
                .containsEntry("version", 2);
        assertThat(periodLinesOf(after)).singleElement()
                .satisfies(l -> assertThat(l).containsEntry("qty", "100"));
        Map<String, Object> correct = historyEntry(historyOf(after), "CORRECT");
        assertThat(correct).containsEntry("reason", "误录11月，调整归属月")
                .containsEntry("actorName", FIN_GRANTED_NICK);
        assertThat(String.valueOf(correct.get("operatedAt"))).isNotBlank();
        assertThat(changeOf(correct, "attribution_month"))
                .containsEntry("before", "2026-11").containsEntry("after", "2026-12");
    }

    private void assertMonthsAndSummaries(String biz, String fin) {
        assertThat(monthView(fin, CODE, "2026-11")).containsEntry("total", "0.00")
                .containsEntry("exists", false);
        assertThat(periodsOf(monthView(fin, CODE, "2026-11"))).isEmpty();
        assertThat(monthView(fin, CODE, "2026-12")).containsEntry("total", "100.00")
                .containsEntry("exists", true);
        List<Map<String, Object>> oldLedger = JsonPath.read(getAs(cookie,
                "/api/reconcileLedger?month=2026-11&project=" + CODE), "$.data.rows");
        assertThat(oldLedger).noneMatch(row -> CODE.equals(row.get("proj")));
        assertThat(ledgerRow(cookie, CODE, "2026-12")).containsEntry("projectReceivable", "100.00");
        assertThat(bizSummary(biz, CODE, "2026-12")).containsEntry("receivable", "100.00")
                .containsEntry("customerTotal", "100.00");
        assertThat(operatingPeriod(cookie, CODE, "2026-12"))
                .containsEntry("projectReceivable", "100.00");
        Map<String, Object> oldOperating = operatingPeriod(cookie, CODE, "2026-11");
        if (oldOperating != null) {
            assertThat(oldOperating.get("projectReceivable")).isNotEqualTo("100.00");
        }
    }

    private void assertInvoiceAfterMove(String invId, Long id, int basisBefore,
            Map<String, String> invoiceBefore, Map<String, String> receiptBefore) {
        assertThat(invoiceFacts(invId)).isEqualTo(invoiceBefore);
        assertThat(receiptFacts(invId)).isEqualTo(receiptBefore);
        assertThat(jdbc.queryForObject("select link_amount::text from fin_invoice_settle_link "
                + "where settle_customer_id = ? and deleted = false", String.class, id))
                .isEqualTo("100.00");
        Map<String, Object> rechecked = diffRow(cookie, invId);
        assertThat(rechecked).containsEntry("checkStatus", "待确认")
                .containsEntry("diffAmount", "10.00").containsEntry("linkedAmount", "100.00")
                .containsEntry("confirmedBy", "").containsEntry("explanation", "");
        assertThat(((Number) rechecked.get("basisVersion")).intValue()).isGreaterThan(basisBefore);
    }

    @Test
    void moveMonthRejectsOccupiedTargetMissingReasonStaleVersionAndUnauthorized() {
        reconProject(9102, CODE, NAME, 9101L, BIZ_NICK, BIZ_NICK);
        String biz = bizCookie();
        Long idA = savePeriodQty(biz, CODE, "2026-11", "2026-11-01", "2026-11-07", 100);
        Long idB = savePeriodQty(biz, CODE, "2026-12", "2026-12-01", "2026-12-07", 50);

        String occupied = movePeriod(biz, CODE, idA, "2026-12", "迁往已录月");
        assertThat(code(occupied)).as(occupied).isEqualTo("STL-0063");
        assertThat(message(occupied)).contains("#" + idB).contains("2026-12").contains("更正原记录");
        assertUnchanged(idA, "2026-11", 1, "100.00");
        assertUnchanged(idB, "2026-12", 1, "50.00");

        String noReason = movePeriod(biz, CODE, idA, "2026-10", null);
        assertThat(code(noReason)).isEqualTo("STL-0054");
        String blankReason = movePeriod(biz, CODE, idA, "2026-10", "   ");
        assertThat(code(blankReason)).isEqualTo("STL-0054");
        String stale = movePeriod(biz, CODE, idA, "2026-10", "过期版本迁月", 99);
        assertThat(code(stale)).isEqualTo("STL-0071");
        String badMonth = movePeriod(biz, CODE, idA, "2026-1", "格式非法");
        assertThat(code(badMonth)).isEqualTo("STL-0005");
        String future = movePeriod(biz, CODE, idA, "2099-01", "未来月");
        assertThat(code(future)).isEqualTo("STL-0042");

        String plainFin = financeSession("move_plain_fin", FIN_PLAIN_NICK,
                "move_plain_fin_rl", FIN_POINTS);
        for (String denied : List.of(plainFin, pmCookie(), employeeCookie())) {
            String body = movePeriod(denied, CODE, idA, "2026-10", "越权迁月");
            assertThat(code(body)).as(body).isEqualTo("STL-0041");
        }
        assertUnchanged(idA, "2026-11", 1, "100.00");
        assertThat(monthView(biz, CODE, "2026-10")).containsEntry("exists", false);
        assertThat(jdbc.queryForObject("select count(*) from biz_trail_record where doc_type = "
                + "'customer_settlement' and action = 'CORRECT'", Integer.class)).isZero();
    }

    @Test
    void movingLegacyExemptRecordToBlankMonthResetsFlagAndRestoresUniqueIndexGuard() {
        reconProject(9102, CODE, NAME, 9101L, BIZ_NICK, BIZ_NICK);
        long combo = jdbc.queryForObject("select id from prj_pricing where project_id = 9102 "
                + "and supplier_id is null and deleted = false limit 1", Long.class);
        String key = lineKey();
        long firstId = insertLegacyOneLine(9102, combo, key, "2026-11", "2026-11-01",
                "2026-11-07", "100", "100.00", "2026-11-01 09:00");
        insertLegacyOneLine(9102, combo, key, "2026-11", "2026-11-08",
                "2026-11-14", "50", "50.00", "2026-11-02 09:00");
        String biz = bizCookie();
        String moved = movePeriod(biz, CODE, firstId, "2026-10", "迁至空白归属月");
        assertThat(code(moved)).as(moved).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select legacy_dup_exempt from settle_customer where id = ?",
                Boolean.class, firstId)).isFalse();
        assertThat(jdbc.queryForObject("select version from settle_customer where id = ?",
                Integer.class, firstId)).isEqualTo(2);
        assertThatThrownBy(() -> jdbc.update("insert into settle_customer "
                + "(project_id, period, amount_total) values (9102, '2026-10', 1)"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void assertUnchanged(Long id, String month, int version, String amount) {
        assertThat(jdbc.queryForObject("select period || '|' || version || '|' || amount_total::text "
                + "from settle_customer where id = ?", String.class, id))
                .isEqualTo(month + "|" + version + "|" + amount);
    }

    private String launchAndConfirmLinkedInvoice(String fin, Long periodId) {
        Map<String, Object> inv = launchInvoice(cookie, 9101L, CODE, "CORR-MOVE-INV",
                "2026-12-05", "90.00", List.of(String.valueOf(periodId)));
        String invId = String.valueOf(inv.get("id"));
        String arCode = jdbc.queryForObject("select code from fin_receivable where invoice_id = ?::bigint",
                String.class, invId);
        assertThat(confirmPay(cookie, arCode, "2026-12-10")).contains("\"code\":\"OK\"");
        Map<String, Object> diff = diffRow(cookie, invId);
        assertThat(diff).containsEntry("diffAmount", "10.00").containsEntry("linkedAmount", "100.00");
        int basis = ((Number) diff.get("basisVersion")).intValue();
        String confirmed = confirmDiff(fin, invId, basis, "按票面确认 10 元差异", "接受差异");
        assertThat(code(confirmed)).as(confirmed).isEqualTo("OK");
        assertThat(diffRow(cookie, invId)).containsEntry("checkStatus", "已确认");
        return invId;
    }
}
