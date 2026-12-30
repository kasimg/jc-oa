package com.jc.oa;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户结算期验收 (reconcile ticket 03): P03 逐行 HALF_UP 后合计、同月多期保留与更正、
 * 同起止日期换月新增拒绝并定位原记录、部分重叠确认、跨月归属改月与时间线 (项目周期见 SettleProjectCycleTest)。
 */
@SuppressWarnings("unchecked")
class SettleCustomerPeriodTest extends SettleCustomerPeriodTestSupport {

    private static final String CODE = "PRJ-PERIOD-03";
    private static final String NAME = "结算期项目";
    private static final String CODE_B = "PRJ-PERIOD-03B";

    @Test
    void p03LineAmountHalvesUpToCentThenSums() {
        fixtureProject(9102, CODE, NAME);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "1.0050", "Q-01", "");
        insertCustomerCombo(9102, "违规归类", "条", "质检", "1.0050", "", "");
        String body = savePeriod(bizCookie(), CODE, "2026-12", "2026-12-01", "2026-12-07",
                List.of(Map.of("pricingKey", pricingKey("9201", "内容审核", "条", "Q-01", ""), "qty", 1),
                        Map.of("pricingKey", pricingKey("9201", "违规归类", "条", "", ""), "qty", 1)));
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> view = dataOf(body);
        assertThat(view).containsEntry("total", "2.02").containsEntry("exists", true)
                .containsEntry("entered", true);
        List<Map<String, Object>> periods = periodsOf(view);
        assertThat(periods).hasSize(1);
        assertThat(periods.get(0)).containsEntry("amount", "2.02").containsEntry("startOn", "2026-12-01")
                .containsEntry("endOn", "2026-12-07").containsEntry("attributionMonth", "2026-12");
        List<Map<String, Object>> lines = periodLinesOf(periods.get(0));
        assertThat(lines).hasSize(2);
        assertThat(lines).extracting(l -> l.get("amount")).containsExactly("1.005", "1.005");
        assertThat(lines).allSatisfy(l -> {
            Map<String, Object> calc = (Map<String, Object>) l.get("calc");
            assertThat(calc).containsEntry("ruleVersion", "MONEY_RULE_V1")
                    .containsEntry("roundedAmount", "1.01").containsEntry("finalAmount", "1.01");
        });
        assertThat(jdbc.queryForObject("select amount_total::text from settle_customer "
                + "where project_id = 9102 and deleted = false", String.class)).isEqualTo("2.02");
        assertThat(jdbc.query("select amount::text from settle_customer_line where deleted = false "
                + "order by sort_no", (rs, i) -> rs.getString(1)))
                .containsExactly("1.005000000000", "1.005000000000");
    }

    @Test
    void legacyMultiPeriodsRetainedAndCorrectionUpdatesTotalWithTimeline() {
        oneLineProject(9102, CODE, NAME);
        long secondId = seedLegacyNovemberRecords(comboIdOf(9102), lineKey());
        String biz = bizCookie();
        Map<String, Object> view = monthView(biz, CODE, "2026-11");
        assertThat(view).containsEntry("total", "450.00").containsEntry("exists", true);
        List<Map<String, Object>> periods = periodsOf(view);
        assertThat(periods).hasSize(4);
        assertThat(periods).extracting(p -> p.get("amount"))
                .containsExactly("100.00", "120.00", "80.00", "150.00");
        assertThat(idOf(periodByStart(periods, "2026-11-08"))).isEqualTo(secondId);
        Long lineId = jdbc.queryForObject("select id from settle_customer_line where customer_id = ? "
                + "and deleted = false", Long.class, secondId);
        // 更正 120 → 125: 同月合计 455, 带行 id 原位更新保留行身份, 时间线保留原值与原因
        Map<String, Object> correctionLine = new LinkedHashMap<>(lineOf(125).get(0));
        correctionLine.put("id", lineId);
        String corrected = savePeriod(biz, CODE, "2026-11", "2026-11-08", "2026-11-14",
                List.of(correctionLine), secondId, null, "客户复核后调整");
        saveOk(corrected);
        Map<String, Object> after = dataOf(corrected);
        assertThat(after).containsEntry("total", "455.00");
        assertThat(periodsOf(after)).hasSize(4);
        assertThat(periodByStart(periodsOf(after), "2026-11-08")).containsEntry("amount", "125.00").containsEntry("version", 2);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false and amount = 125 and id = ?", Integer.class, secondId, lineId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ?",
                Integer.class, secondId)).isEqualTo(1);
        List<Map<String, Object>> trail = timelineRows(cookie,
                "project=" + CODE + "&doc=CS-" + secondId);
        assertThat(trail).isNotEmpty();
        assertThat(trail.get(0)).containsEntry("docType", "customer_settlement")
                .containsEntry("docId", String.valueOf(secondId)).containsEntry("docVersion", 2)
                .containsEntry("reason", "客户复核后调整").containsEntry("action", "CORRECT");
        Map<String, Map<String, Object>> changes = changesOf(trail.get(0));
        assertThat(changes.get("amount")).containsEntry("before", "120.00").containsEntry("after", "125.00");
    }

    @Test
    void monthOccupancyReplacesDateUniquenessAndPartialOverlap() {
        oneLineProject(9102, CODE, NAME);
        String biz = bizCookie();
        String first = saveOk(savePeriod(biz, CODE, "2026-11", "2026-11-01", "2026-11-07", lineOf(100)));
        Long firstId = idOf(periodsOf(dataOf(first)).get(0));
        // 同月不同起止日期: 仍拒并指向原记录 (按归属月唯一, 不再按起止日期)
        String dup = savePeriod(biz, CODE, "2026-11", "2026-11-08", "2026-11-14", lineOf(10));
        assertThat(code(dup)).isEqualTo("STL-0063");
        assertThat(message(dup)).contains("#" + firstId).contains("2026-11");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where project_id = 9102 "
                + "and deleted = false", Integer.class)).isEqualTo(1);
        // 不同归属月各自独立: 相同/重叠起止日期不再查重或要求确认
        String dec = savePeriod(biz, CODE, "2026-12", "2026-11-01", "2026-11-07", lineOf(120));
        saveOk(dec);
        assertThat(periodsOf(dataOf(dec))).singleElement()
                .satisfies(p -> assertThat(p).containsEntry("startOn", "2026-11-01")
                        .containsEntry("attributionMonth", "2026-12"));
        assertThat(dataOf(dec)).containsEntry("total", "120.00");
        String dupDec = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-10", lineOf(10));
        assertThat(code(dupDec)).isEqualTo("STL-0063");
    }

    @Test
    void crossMonthAttributionCorrectionUpdatesBothMonthsAndTimeline() {
        oneLineProject(9102, CODE, NAME);
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-11", "2026-11-21", "2026-12-20", lineOf(300));
        saveOk(saved);
        Long id = idOf(periodsOf(dataOf(saved)).get(0));
        assertThat(dataOf(saved)).containsEntry("total", "300.00").containsEntry("month", "2026-11");
        assertThat(monthView(biz, CODE, "2026-12")).containsEntry("total", "0.00")
                .containsEntry("exists", false);
        String noReason = savePeriod(biz, CODE, "2026-12", "2026-11-21", "2026-12-20", lineOf(300),
                id, null, null);
        assertThat(code(noReason)).isEqualTo("STL-0054");
        String moved = savePeriod(biz, CODE, "2026-12", "2026-11-21", "2026-12-20", lineOf(300),
                id, null, "双方确认改归12月");
        saveOk(moved);
        assertThat(dataOf(moved)).containsEntry("month", "2026-12").containsEntry("total", "300.00");
        assertThat(monthView(biz, CODE, "2026-11")).containsEntry("total", "0.00")
                .containsEntry("exists", false);
        assertThat(monthView(biz, CODE, "2026-12")).containsEntry("total", "300.00")
                .containsEntry("exists", true);
        List<Map<String, Object>> trail = timelineRows(cookie, "project=" + CODE + "&doc=CS-" + id);
        assertThat(trail).hasSize(2);
        Map<String, Object> correctRow = trail.stream().filter(r -> "CORRECT".equals(r.get("action")))
                .findFirst().orElseThrow();
        assertThat(correctRow).containsEntry("reason", "双方确认改归12月");
        assertThat(changesOf(correctRow).get("attribution_month"))
                .containsEntry("before", "2026-11").containsEntry("after", "2026-12");
    }

    @Test
    void legacyMultiPeriodsAggregateInSummaryAndReconcileLedger() {
        oneLineProject(9102, CODE, NAME);
        long combo = comboIdOf(9102);
        String key = lineKey();
        insertLegacyOneLine(9102, combo, key, "2026-11", "2026-11-01", "2026-11-07", "100", "100",
                "2026-11-01 09:00");
        insertLegacyOneLine(9102, combo, key, "2026-11", "2026-11-08", "2026-11-14", "120", "120",
                "2026-11-02 09:00");
        String biz = bizCookie();
        Map<String, Object> summary = rowsOf(
                getAs(biz, "/api/settleBizSummary?project=" + CODE + "&month=2026-11"));
        assertThat(summary).containsEntry("customerEntered", true)
                .containsEntry("customerTotal", "220.00").containsEntry("receivable", "220.00");
        String ledgerBody = getAs(cookie, "/api/reconcileLedger?month=2026-11&project=" + CODE);
        assertThat(code(ledgerBody)).isEqualTo("OK");
        List<Map<String, Object>> monthRows = com.jayway.jsonpath.JsonPath.parse(ledgerBody)
                .read("$.data.rows");
        Map<String, Object> hit = monthRows.stream()
                .filter(r -> CODE.equals(r.get("proj")) && "2026-11".equals(r.get("month")))
                .findFirst().orElseThrow();
        assertThat(hit).containsEntry("projectReceivable", "220.00").containsEntry("customerSettled", true);
    }

    private long seedLegacyNovemberRecords(long combo, String key) {
        insertLegacyOneLine(9102, combo, key, "2026-11", "2026-11-01", "2026-11-07", "100", "100",
                "2026-11-01 09:00");
        long secondId = insertLegacyOneLine(9102, combo, key, "2026-11", "2026-11-08", "2026-11-14",
                "120", "120", "2026-11-02 09:00");
        insertLegacyOneLine(9102, combo, key, "2026-11", "2026-11-15", "2026-11-21", "80", "80",
                "2026-11-03 09:00");
        insertLegacyOneLine(9102, combo, key, "2026-11", "2026-11-22", "2026-11-28", "150", "150",
                "2026-11-04 09:00");
        return secondId;
    }

    private long comboIdOf(long projectId) {
        return jdbc.queryForObject("select id from prj_pricing where project_id = ? "
                + "and supplier_id is null and deleted = false limit 1", Long.class, projectId);
    }

    private String saveOk(String body) {
        assertThat(code(body)).as(body).isEqualTo("OK");
        return body;
    }

    @Test
    void pastPeriodBackfillAndFutureMonthStillRejected() {
        oneLineProject(9102, CODE, NAME);
        String biz = bizCookie();
        saveOk(savePeriod(biz, CODE, "2026-08", "2026-08-01", "2026-08-31", lineOf(10)));
        assertThat(monthView(biz, CODE, "2026-08")).containsEntry("total", "10.00")
                .containsEntry("exists", true);
        assertThat(monthRow(biz, CODE, "2026-08")).containsEntry("exists", true)
                .containsEntry("total", "10.00");
        String future = savePeriod(biz, CODE, "2999-01", "2026-12-01", "2026-12-07", lineOf(1));
        assertThat(code(future)).isEqualTo("STL-0042");
        String badDates = savePeriod(biz, CODE, "2026-10", "2026-10-08", "2026-10-01", lineOf(1));
        assertThat(code(badDates)).isEqualTo("STL-0056");
        assertThat(LocalDate.now().getYear()).isPositive();
    }
}
