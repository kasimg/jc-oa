package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户结算含税总额模式验收 (operating-accounts ticket 01; ticket 05 按月唯一):
 * 总额只计一次项目应收、不叠加/不反推明细行、不虚构逐行差额;
 * 升级前同月多笔样本 (明细 60 万 + 总额 40 万) 按月合计 100 万;
 * 项目×归属月占用: 明细/总额/零元均占当月, 不同月份独立, 值域同明细模式。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety") class SettleCustomerGrossTotalTest extends SettleCustomerFinanceTestSupport {

    private static final String CODE = "PRJ-OA-T01-GROSS";
    private static final String CODE_ONLY = "PRJ-OA-T01-GROSSONLY";
    private static final String FIN_USER = "oa_t01_gross_fin";
    private static final String PK = pricingKey("9201", "内容审核", "条", "Q-01", "");

    @Test
    void legacySameMonthDetailPlusGrossAggregatesToReceivableAndIgnoresLines() {
        reconProject(9102, CODE, "含税总额项目", 9101L, BIZ_NICK, BIZ_NICK);
        String fin = financeSession(FIN_USER, FIN_GRANTED_NICK, "oa_t01_gross_fin_rl", FIN_POINTS);
        grantFinance(9102, FIN_USER, FIN_GRANTED_NICK);
        long combo = jdbc.queryForObject("select id from prj_pricing where project_id = 9102 "
                + "and supplier_id is null and deleted = false limit 1", Long.class);
        long detailId = insertLegacyOneLine(9102, combo, PK, "2026-11", "2026-11-01",
                "2026-11-07", "600000", "600000", "2026-11-01 09:00");
        long grossId = insertLegacyPeriod(9102, "2026-11", "2026-11-21", "2026-12-20",
                "400000.00", "gross", "2026-11-21 09:00");
        Map<String, Object> view = monthView(fin, CODE, "2026-11");
        assertThat(view).containsEntry("month", "2026-11").containsEntry("total", "1000000.00")
                .containsEntry("exists", true).containsEntry("entered", true);
        List<Map<String, Object>> periods = periodsOf(view);
        assertThat(periods).hasSize(2);
        Map<String, Object> gross = periodByStart(periods, "2026-11-21");
        assertThat(gross).containsEntry("mode", "gross").containsEntry("attributionMonth", "2026-11")
                .containsEntry("amount", "400000.00").containsEntry("endOn", "2026-12-20")
                .containsEntry("lineCount", 0).containsEntry("id", String.valueOf(grossId));
        assertThat(periodLinesOf(gross)).isEmpty();
        assertThat(periodByStart(periods, "2026-11-01")).containsEntry("mode", "detail")
                .containsEntry("amount", "600000.00").containsEntry("id", String.valueOf(detailId));
        assertThat(jdbc.queryForObject("select settlement_mode || '|' || amount_total::text "
                + "from settle_customer where id = ?", String.class, grossId)).isEqualTo("gross|400000.00");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line "
                + "where customer_id = ? and deleted = false", Integer.class, grossId)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line scl join "
                + "settle_customer sc on sc.id = scl.customer_id where sc.project_id = 9102 "
                + "and scl.deleted = false", Integer.class)).isEqualTo(1);
        List<Map<String, Object>> lines = linesOf(view);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0)).containsEntry("amount", "600000.00");
        assertThat(ledgerRow(cookie, CODE, "2026-11")).containsEntry("projectReceivable", "1000000.00")
                .containsEntry("customerSettled", true);
        assertThat(bizSummary(fin, CODE, "2026-11")).containsEntry("customerTotal", "1000000.00")
                .containsEntry("receivable", "1000000.00");
        assertThat(monthRow(fin, CODE, "2026-11")).containsEntry("total", "1000000.00")
                .containsEntry("periodCount", 2);
    }

    @Test
    void grossOnlyHasNoLineDiffsZeroAllowedAndMonthOccupancyRulesApply() {
        reconProject(9104, CODE_ONLY, "纯总额项目", 9103L, BIZ_NICK, BIZ_NICK);
        String fin = financeSession("oa_t01_gross_fin2", FIN_GRANTED_NICK,
                "oa_t01_gross_fin2_rl", FIN_POINTS);
        grantFinance(9104, "oa_t01_gross_fin2", FIN_GRANTED_NICK);
        String saved = postAs(fin, SAVE_URL, grossBody(CODE_ONLY, "2026-11", "2026-11-01",
                "2026-11-30", "400000", lineOf(999), null, null));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> view = dataOf(saved);
        assertThat(view).containsEntry("total", "400000.00");
        assertThat(linesOf(view)).isEmpty();
        assertThat(periodLinesOf(periodsOf(view).get(0))).isEmpty();
        assertThat(periodsOf(view).get(0)).containsEntry("mode", "gross").containsEntry("lineCount", 0);
        assertThat(ledgerRow(cookie, CODE_ONLY, "2026-11"))
                .containsEntry("projectReceivable", "400000.00");
        Map<String, Object> summary = bizSummary(fin, CODE_ONLY, "2026-11");
        assertThat(summary).containsEntry("customerTotal", "400000.00")
                .containsEntry("receivable", "400000.00").containsEntry("balance", "400000.00");
        String zero = postAs(fin, SAVE_URL, grossBody(CODE_ONLY, "2026-10", "2026-10-01",
                "2026-10-31", "0", null, null, null));
        assertThat(code(zero)).as(zero).isEqualTo("OK");
        assertThat(periodsOf(dataOf(zero))).singleElement()
                .satisfies(p -> assertThat(p).containsEntry("mode", "gross")
                        .containsEntry("amount", "0.00"));
        assertThat(code(postAs(fin, SAVE_URL, grossBody(CODE_ONLY, "2026-10",
                "2026-10-01", "2026-10-31", "1", null, null, null)))).isEqualTo("STL-0063");
        assertMonthOccupancyRules(fin);
        assertGrossInvalidValues(fin);
    }

    private void assertMonthOccupancyRules(String fin) {
        String dup = postAs(fin, SAVE_URL, detailBody(CODE_ONLY, "2026-11", "2026-11-01",
                "2026-11-30", lineOf(10), null, null));
        assertThat(code(dup)).isEqualTo("STL-0063");
        String overlap = postAs(fin, SAVE_URL, grossBody(CODE_ONLY, "2026-11", "2026-11-10",
                "2026-11-20", "10", lineOf(1), null, null));
        assertThat(code(overlap)).isEqualTo("STL-0063");
        // 不同归属月独立: 与已有月份相同/重叠日期不查重、不需确认
        String dec = postAs(fin, SAVE_URL, grossBody(CODE_ONLY, "2026-12", "2026-11-10",
                "2026-11-20", "10", lineOf(1), null, null));
        assertThat(code(dec)).as(dec).isEqualTo("OK");
        assertThat(periodsOf(dataOf(dec))).singleElement()
                .satisfies(p -> assertThat(p).containsEntry("amount", "10.00")
                        .containsEntry("mode", "gross").containsEntry("attributionMonth", "2026-12"));
        assertThat(code(postAs(fin, SAVE_URL, grossBody(CODE_ONLY, "2026-12", "2026-12-01",
                "2026-12-10", "1", null, null, null)))).isEqualTo("STL-0063");
    }

    private void assertGrossInvalidValues(String fin) {
        String negative = postAs(fin, SAVE_URL, grossBody(CODE_ONLY, "2026-10", "2026-10-01",
                "2026-10-31", "-1", null, null, null));
        assertThat(code(negative)).isEqualTo("STL-0060");
        String missing = postAs(fin, SAVE_URL, grossBody(CODE_ONLY, "2026-10", "2026-10-01",
                "2026-10-31", null, null, null, null));
        assertThat(code(missing)).isEqualTo("STL-0060");
        String overflow = postAs(fin, SAVE_URL, grossBody(CODE_ONLY, "2026-10", "2026-10-01",
                "2026-10-31", "100000000000000.00", null, null, null));
        assertThat(code(overflow)).as(overflow).isEqualTo("STL-0005");
        String max = postAs(fin, SAVE_URL, grossBody(CODE_ONLY, "2026-09", "2026-09-01",
                "2026-09-30", "99999999999999.99", null, null, null));
        assertThat(code(max)).as(max).isEqualTo("OK");
        Map<String, Object> badMode = grossBody(CODE_ONLY, "2026-10", "2026-10-01", "2026-10-31",
                "10", null, null, null);
        badMode.put("mode", "unknown");
        assertThat(code(postAs(fin, SAVE_URL, badMode))).isEqualTo("STL-0059");
    }
}
