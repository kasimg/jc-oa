package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 每月一张客户结算验收 (pricing-monthly-settlement ticket 05):
 * 项目×归属月决定新建资格; 空月可新建, 已有任一有效记录只允许更正原记录;
 * 改起止日期不能新增同月第二张, 不同项目/月份各自独立;
 * 升级前同月多笔按月汇总、逐笔更正并保留身份/明细/时间线/发票关系;
 * 明细/含税总额/明确零元均占用当月, 未录入仍可区分; 过期版本失败不覆盖。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class SettleCustomerMonthlyUniquenessTest extends SettleCustomerFinanceTestSupport {

    private static final String CODE = "PRJ-MUNIQ-05";
    private static final String NAME = "按月唯一项目";
    private static final String CODE_B = "PRJ-MUNIQ-05B";
    private static final String PK1 = pricingKey("9201", "内容审核", "条", "Q-01", "");

    @Test
    void createOccupiesMonthAndSecondCreateRejectedEvenWithDifferentDates() {
        oneLineProject(9102, CODE, NAME);
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-11", "2026-11-01", "2026-11-07", lineOf(100));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Long id = idOf(periodsOf(dataOf(saved)).get(0));
        String dup = savePeriod(biz, CODE, "2026-11", "2026-11-08", "2026-11-14", lineOf(200));
        assertThat(code(dup)).isEqualTo("STL-0063");
        assertThat(message(dup)).contains("#" + id).contains("2026-11");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where project_id = 9102 "
                + "and deleted = false", Integer.class)).isEqualTo(1);
        Map<String, Object> view = monthView(biz, CODE, "2026-11");
        assertThat(view).containsEntry("total", "100.00").containsEntry("exists", true);
        assertThat(periodsOf(view)).hasSize(1);
        assertThat(monthRow(biz, CODE, "2026-11")).containsEntry("periodCount", 1)
                .containsEntry("total", "100.00");
        assertThat(ledgerRow(cookie, CODE, "2026-11")).containsEntry("projectReceivable", "100.00");
        assertThat(bizSummary(biz, CODE, "2026-11")).containsEntry("receivable", "100.00")
                .containsEntry("customerTotal", "100.00");
    }

    @Test
    void correctionChangesDatesWithoutCreatingSecondRecord() {
        oneLineProject(9102, CODE, NAME);
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-11", "2026-11-01", "2026-11-07", lineOf(100));
        Long id = idOf(periodsOf(dataOf(saved)).get(0));
        String corrected = savePeriod(biz, CODE, "2026-11", "2026-11-03", "2026-11-12",
                lineOf(100), id, null, "调整为实际验收期间");
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        Map<String, Object> view = dataOf(corrected);
        assertThat(view).containsEntry("total", "100.00");
        assertThat(periodsOf(view)).singleElement().satisfies(p -> assertThat(p)
                .containsEntry("id", String.valueOf(id)).containsEntry("startOn", "2026-11-03")
                .containsEntry("endOn", "2026-11-12").containsEntry("version", 2));
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where project_id = 9102 "
                + "and deleted = false", Integer.class)).isEqualTo(1);
    }

    @Test
    void differentProjectsAndMonthsAreIndependent() {
        oneLineProject(9102, CODE, NAME);
        oneLineProject(9103, CODE_B, "按月唯一项目B");
        String biz = bizCookie();
        assertThat(code(savePeriod(biz, CODE, "2026-11", "2026-11-01", "2026-11-07",
                lineOf(100)))).isEqualTo("OK");
        assertThat(code(savePeriod(biz, CODE_B, "2026-11", "2026-11-01", "2026-11-07",
                lineOf(70)))).isEqualTo("OK");
        assertThat(code(savePeriod(biz, CODE, "2026-10", "2026-10-01", "2026-10-07",
                lineOf(40)))).isEqualTo("OK");
        assertThat(monthView(biz, CODE, "2026-11")).containsEntry("total", "100.00");
        assertThat(monthView(biz, CODE_B, "2026-11")).containsEntry("total", "70.00");
        assertThat(monthView(biz, CODE, "2026-10")).containsEntry("total", "40.00");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where deleted = false",
                Integer.class)).isEqualTo(3);
    }

    @Test
    void legacyMultiMonthAggregatesAndCorrectsPerRecordPreservingIdentityAndInvoice() {
        seedLegacyMultiMonth();
        long id1 = legacyId(0);
        long id2 = legacyId(1);
        launchInvoice(cookie, 9101L, CODE, "MUNIQ-INV-01", "2026-12-05", "100.00",
                List.of(String.valueOf(id1)));
        String biz = bizCookie();
        Map<String, Object> view = monthView(biz, CODE, "2026-11");
        assertLegacyMultiView(view, id1, id2);
        assertThat(monthRow(biz, CODE, "2026-11")).containsEntry("total", "220.00")
                .containsEntry("periodCount", 2);
        String dup = savePeriod(biz, CODE, "2026-11", "2026-11-15", "2026-11-21", lineOf(50));
        assertThat(code(dup)).isEqualTo("STL-0063");
        assertThat(message(dup)).contains("#" + id1);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where project_id = 9102 "
                + "and deleted = false", Integer.class)).isEqualTo(2);
        String corrected = savePeriod(biz, CODE, "2026-11", "2026-11-08", "2026-11-14",
                lineOf(125), id2, null, "第二笔补录");
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        assertLegacyCorrected(dataOf(corrected), id1, id2);
    }

    private void seedLegacyMultiMonth() {
        reconProject(9102, CODE, NAME, 9101L, BIZ_NICK, BIZ_NICK);
        long combo = jdbc.queryForObject("select id from prj_pricing where project_id = 9102 "
                + "and supplier_id is null and deleted = false limit 1", Long.class);
        long id1 = insertLegacyPeriod(9102, "2026-11", "2026-11-01", "2026-11-07", "100.00",
                "detail", "2026-11-01 09:00");
        long id2 = insertLegacyPeriod(9102, "2026-11", "2026-11-08", "2026-11-14", "120.00",
                "detail", "2026-11-02 10:00");
        insertLegacyPeriodLine(id1, combo, PK1, "标注", "1", "100", "100", "100", "0", "100", 0);
        insertLegacyPeriodLine(id2, combo, PK1, "标注", "1", "120", "120", "100", "0", "120", 0);
    }

    private long legacyId(int index) {
        List<Long> ids = jdbc.queryForList("select id from settle_customer where project_id = 9102 "
                + "and period = '2026-11' and deleted = false order by id", Long.class);
        return ids.get(index);
    }

    private void assertLegacyMultiView(Map<String, Object> view, long id1, long id2) {
        assertThat(view).containsEntry("exists", true).containsEntry("total", "220.00");
        List<Map<String, Object>> periods = periodsOf(view);
        assertThat(periods).hasSize(2);
        Map<String, Object> first = periodByStart(periods, "2026-11-01");
        assertThat(first).containsEntry("id", String.valueOf(id1))
                .containsEntry("attributionMonth", "2026-11").containsEntry("amount", "100.00")
                .containsEntry("createdAt", "2026-11-01 09:00").containsEntry("version", 1);
        Map<String, Object> second = periodByStart(periods, "2026-11-08");
        assertThat(second).containsEntry("id", String.valueOf(id2)).containsEntry("amount", "120.00")
                .containsEntry("createdAt", "2026-11-02 10:00").containsEntry("version", 1);
        assertThat(periodLinesOf(first)).hasSize(1);
        assertThat(periodLinesOf(second)).hasSize(1);
    }

    private void assertLegacyCorrected(Map<String, Object> view, long id1, long id2) {
        assertThat(view).containsEntry("total", "225.00");
        assertThat(periodsOf(view)).hasSize(2);
        assertThat(periodByStart(periodsOf(view), "2026-11-01")).containsEntry("amount", "100.00")
                .containsEntry("version", 1);
        assertThat(periodByStart(periodsOf(view), "2026-11-08")).containsEntry("amount", "125.00")
                .containsEntry("version", 2);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false and qty = 100", Integer.class, id1)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false and qty = 125", Integer.class, id2)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from biz_trail_record where doc_type = "
                + "'customer_settlement' and doc_id = ?", Integer.class, id2)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from biz_trail_record where doc_type = "
                + "'customer_settlement' and doc_id = ?", Integer.class, id1)).isEqualTo(0);
        assertThat(jdbc.queryForObject("select link_amount::text from fin_invoice_settle_link "
                + "where settle_customer_id = ? and deleted = false", String.class, id1))
                .isEqualTo("100.00");
    }

    @Test
    void staleVersionCorrectionFailsWithoutOverwriting() {
        oneLineProject(9102, CODE, NAME);
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-11", "2026-11-01", "2026-11-07", lineOf(100));
        Long id = idOf(periodsOf(dataOf(saved)).get(0));
        assertThat(code(savePeriod(biz, CODE, "2026-11", "2026-11-01", "2026-11-07",
                lineOf(110), id, 1, "客户复核调整"))).isEqualTo("OK");
        String stale = savePeriod(biz, CODE, "2026-11", "2026-11-01", "2026-11-07",
                lineOf(999), id, 1, "过期版本覆盖");
        assertThat(code(stale)).isEqualTo("STL-0071");
        assertThat(jdbc.queryForObject("select amount_total::text || '|' || version from settle_customer "
                + "where id = ?", String.class, id)).isEqualTo("110.00|2");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false and qty = 999", Integer.class, id)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false and qty = 110", Integer.class, id)).isEqualTo(1);
        assertThat(monthView(biz, CODE, "2026-11")).containsEntry("total", "110.00");
    }

    @Test
    void detailGrossAndZeroAllOccupyMonthAndUnrecordedDistinguishable() {
        reconProject(9102, CODE, NAME, 9101L, BIZ_NICK, BIZ_NICK);
        String fin = financeSession("muniq_fin", FIN_GRANTED_NICK, "muniq_fin_rl", FIN_POINTS);
        grantFinance(9102, "muniq_fin", FIN_GRANTED_NICK);
        assertThat(code(savePeriod(bizCookie(), CODE, "2026-11", "2026-11-01", "2026-11-07",
                lineOf(10)))).isEqualTo("OK");
        assertThat(code(savePeriod(bizCookie(), CODE, "2026-11", "2026-11-08", "2026-11-14",
                lineOf(20)))).isEqualTo("STL-0063");
        String gross = postAs(fin, SAVE_URL, grossBody(CODE, "2026-10", "2026-10-01", "2026-10-31",
                "400", lineOf(9), null, null));
        assertThat(code(gross)).as(gross).isEqualTo("OK");
        String grossDup = postAs(fin, SAVE_URL, grossBody(CODE, "2026-10", "2026-10-01", "2026-10-31",
                "500", lineOf(9), null, null));
        assertThat(code(grossDup)).isEqualTo("STL-0063");
        String zero = savePeriod(bizCookie(), CODE, "2026-09", "2026-09-01", "2026-09-30",
                lineOf(0));
        assertThat(code(zero)).as(zero).isEqualTo("OK");
        assertThat(monthView(bizCookie(), CODE, "2026-09")).containsEntry("exists", true)
                .containsEntry("entered", true).containsEntry("total", "0.00");
        assertThat(monthRow(bizCookie(), CODE, "2026-09")).containsEntry("exists", true)
                .containsEntry("entered", true).containsEntry("total", "0.00")
                .containsEntry("periodCount", 1);
        assertThat(code(savePeriod(bizCookie(), CODE, "2026-09", "2026-09-01", "2026-09-30",
                lineOf(0)))).isEqualTo("STL-0063");
        Map<String, Object> never = monthView(bizCookie(), CODE, "2026-08");
        assertThat(never).containsEntry("exists", false).containsEntry("entered", false)
                .containsEntry("total", "0.00");
        assertThat(periodsOf(never)).isEmpty();
        assertThat(monthRow(bizCookie(), CODE, "2026-08")).containsEntry("exists", false)
                .containsEntry("entered", false).containsEntry("total", "0.00")
                .containsEntry("periodCount", 0);
        assertModeSwitchKeepsOneRecord(fin);
    }

    private void assertModeSwitchKeepsOneRecord(String fin) {
        Map<String, Object> oct = monthView(fin, CODE, "2026-10");
        Long grossId = idOf(periodsOf(oct).get(0));
        String switched = postAs(fin, SAVE_URL, detailBody(CODE, "2026-10", "2026-10-01",
                "2026-10-31", lineOf(25), grossId, "改按明细"));
        assertThat(code(switched)).as(switched).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where project_id = 9102 "
                + "and period = '2026-10' and deleted = false", Integer.class)).isEqualTo(1);
        assertThat(dataOf(switched)).containsEntry("total", "25.00");
        assertThat(code(postAs(fin, SAVE_URL, detailBody(CODE, "2026-10", "2026-10-15",
                "2026-10-20", lineOf(7), null, null)))).isEqualTo("STL-0063");
        assertThat(jdbc.queryForObject("select settlement_mode || '|' || version from settle_customer "
                + "where id = ?", String.class, grossId)).isEqualTo("detail|2");
    }
}
