package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户结算明细系数/奖惩验收 (V391):
 * 行最终金额 = ROUND(amount×coef/100, 2, HALF_UP) + bonus; 行级明细落库并随调价历史留存;
 * amount_total 存最终合计供下游应收/对账/开票/会计/经营复用; 更正系数/奖惩属敏感变更必填原因.
 */
@SuppressWarnings("unchecked")
class SettleCustomerCoefBonusTest extends SettleCustomerPeriodTestSupport {

    private static final String CODE = "PRJ-COEF-01";
    private static final String NAME = "系数奖惩项目";
    private static final String PK1 = pricingKey("9201", "内容审核", "条", "Q-01", "首采");
    private static final String PK2 = pricingKey("9202", "语音采集", "小时", "", "二采");

    /** 调价历史不在 SettleTestSupport 公共清理表内; 本类逐例清, 避免重置序列后 dedup 键串例 */
    @BeforeEach
    void cleanPricingHistory() {
        cleanTables("pricing_history");
        resetSequence("pricing_history");
    }

    @Test
    void detailCoefBonusCalcsFinalPersistsLineAndDownstreamUsesFinal() {
        fixtureProject(9102, CODE, NAME);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "5", "Q-01", "首采");
        insertCustomerCombo(9102, "语音采集", "小时", "采集", "4.3505", null, "二采");
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-07", List.of(
                lineWithAr(PK1, 5, 2000, 90, 200), lineWithAr(PK2, 4.3505, 1000, 95, null)));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> view = dataOf(saved);
        assertThat(view).containsEntry("total", "13332.98");
        assertDetailView(view);
        assertDownstreamAndHistory(biz);
    }

    private void assertDetailView(Map<String, Object> view) {
        List<Map<String, Object>> lines = linesOf(view);
        assertThat(lines.get(0)).containsEntry("amount", "10000.00").containsEntry("coef", 90)
                .containsEntry("bonus", "200.00").containsEntry("finalAmount", "9200.00");
        assertThat(lines.get(1)).containsEntry("amount", "4350.50").containsEntry("coef", 95)
                .containsEntry("bonus", "0.00").containsEntry("finalAmount", "4132.98");
        Map<String, Object> calc = (Map<String, Object>) lines.get(0).get("calc");
        assertThat(calc).containsEntry("coef", 90).containsEntry("scaledPreRound", "9000")
                .containsEntry("roundedAmount", "9000.00").containsEntry("manualAdjustment", "200.00")
                .containsEntry("finalAmount", "9200.00");
        Map<String, Object> periodLine = periodLinesOf(periodsOf(view).get(0)).get(0);
        assertThat(periodLine).containsEntry("coef", 90).containsEntry("bonus", "200.00")
                .containsEntry("finalAmount", "9200.00");
        assertThat(jdbc.queryForObject("select coef || '|' || bonus::text || '|' || final_amount::text "
                + "|| '|' || (calc_basis->>'coef') from settle_customer_line where pricing_key = ? "
                + "and deleted = false", String.class, PK1)).isEqualTo("90|200.00|9200.00|90");
        assertThat(jdbc.queryForObject("select amount_total::text from settle_customer "
                + "where project_id = 9102 and deleted = false", String.class)).isEqualTo("13332.98");
    }

    private void assertDownstreamAndHistory(String biz) {
        Map<String, Object> summary = rowsOf(getAs(biz,
                "/api/settleBizSummary?project=" + CODE + "&month=2026-12"));
        assertThat(summary).containsEntry("customerTotal", "13332.98")
                .containsEntry("receivable", "13332.98");
        List<Map<String, Object>> groups = (List<Map<String, Object>>) summary.get("groups");
        assertThat(groups).extracting(g -> g.get("customerStageName") + "|" + g.get("customerAmount"))
                .containsExactly("标注+质检|9200.00", "采集|4132.98");
        List<Map<String, Object>> histories = jdbc.queryForList("select side, entry_kind, "
                + "customer_amount::text as customer_amount, coef, bonus::text as bonus, "
                + "final_amount::text as final_amount, snapshot->'line'->>'coef' as snap_coef, "
                + "snapshot->'line'->>'finalAmount' as snap_final from pricing_history "
                + "where deleted = false order by id");
        assertThat(histories).as(histories.toString()).isNotEmpty();
        Map<String, Object> history = histories.stream()
                .filter(h -> "10000.00".equals(h.get("customer_amount"))).findFirst().orElseThrow();
        assertThat(history).containsEntry("side", "customer").containsEntry("entry_kind", "customer_settlement")
                .containsEntry("coef", 90).containsEntry("bonus", "200.00")
                .containsEntry("final_amount", "9200.00").containsEntry("snap_coef", "90")
                .containsEntry("snap_final", "9200.00");
    }

    private static Map<String, Object> lineWithAr(String pricingKey, Object ar, Object qty,
            Object coef, Object bonus) {
        Map<String, Object> line = line(pricingKey, qty, coef, bonus);
        line.put("ar", ar);
        return line;
    }

    @Test
    void coefBonusValidationAndZeroTotalRules() {
        fixtureProject(9102, CODE, NAME);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "10", "Q-01", "首采");
        String biz = bizCookie();
        String baseUrl = "/api/settle/customer-save";
        assertThat(code(postAs(biz, baseUrl, detailBody("2026-12-01", "2026-12-07",
                List.of(line(PK1, 1, 101, null)))))).isEqualTo("STL-0011");
        assertThat(code(postAs(biz, baseUrl, detailBody("2026-12-01", "2026-12-07",
                List.of(line(PK1, 1, -1, null)))))).isEqualTo("STL-0011");
        assertThat(code(postAs(biz, baseUrl, detailBody("2026-12-01", "2026-12-07",
                List.of(line(PK1, 1, 50.5, null)))))).isEqualTo("STL-0011");
        assertThat(code(postAs(biz, baseUrl, detailBody("2026-12-01", "2026-12-07",
                List.of(line(PK1, 1, 100, "abc")))))).isEqualTo("STL-0005");
        assertThat(code(postAs(biz, baseUrl, detailBody("2026-12-01", "2026-12-07",
                List.of(line(PK1, 1, 100, -11)))))).isEqualTo("STL-0062");
        String zero = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-07",
                List.of(line(PK1, 0, 100, 0)));
        assertThat(code(zero)).as(zero).isEqualTo("OK");
        assertThat(dataOf(zero)).containsEntry("total", "0.00");
        String bonusOnly = savePeriod(biz, CODE, "2026-11", "2026-11-08", "2026-11-14",
                List.of(line(PK1, 0, 100, 100)));
        assertThat(code(bonusOnly)).as(bonusOnly).isEqualTo("OK");
        assertThat(dataOf(bonusOnly)).containsEntry("total", "100.00");
        Map<String, Object> grossBody = new LinkedHashMap<>();
        grossBody.put("project", CODE);
        grossBody.put("month", "2026-10");
        grossBody.put("startOn", "2026-10-15");
        grossBody.put("endOn", "2026-10-21");
        grossBody.put("mode", "gross");
        grossBody.put("grossTotal", "500");
        grossBody.put("lines", List.of(line(PK1, 9, 50, 999)));
        String gross = postAs(biz, baseUrl, grossBody);
        assertThat(code(gross)).as(gross).isEqualTo("OK");
        assertThat(dataOf(gross)).containsEntry("total", "500.00");
        assertThat(linesOf(dataOf(gross))).isEmpty();
    }

    @Test
    void correctingCoefOrBonusRequiresReasonEvenIfTotalUnchangedKeepsLineIdentity() {
        fixtureProject(9102, CODE, NAME);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "5", "Q-01", "首采");
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-07",
                List.of(line(PK1, 10, 100, 0)));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        assertThat(dataOf(saved)).containsEntry("total", "50.00");
        Long periodId = idOf(periodsOf(dataOf(saved)).get(0));
        Long lineId = jdbc.queryForObject("select id from settle_customer_line where customer_id = ? "
                + "and deleted = false", Long.class, periodId);
        Map<String, Object> correctionLine = line(PK1, 10, 90, 5);
        correctionLine.put("id", lineId);
        String noReason = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-07",
                List.of(correctionLine), periodId, null, null);
        assertThat(code(noReason)).as(noReason).isEqualTo("STL-0054");
        String corrected = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-07",
                List.of(correctionLine), periodId, null, "系数调整");
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        assertThat(dataOf(corrected)).containsEntry("total", "50.00");
        Map<String, Object> period = periodsOf(dataOf(corrected)).get(0);
        assertThat(period).containsEntry("version", 2);
        assertThat(periodLinesOf(period).get(0)).containsEntry("coef", 90)
                .containsEntry("bonus", "5.00").containsEntry("finalAmount", "50.00");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false and id = ? and coef = 90 and bonus::text = '5.00' "
                + "and final_amount::text = '50.00'", Integer.class, periodId, lineId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ?",
                Integer.class, periodId)).isEqualTo(1);
    }

    @Test
    void bonusOverflowRejectedAndLegacyMultiPeriodMixedCoefAggregated() {
        fixtureProject(9102, CODE, NAME);
        long combo = insertCustomerCombo(9102, "内容审核", "条", "标注", "1", "Q-01", "首采");
        String biz = bizCookie();
        // C-09: bonus 超 NUMERIC(16,2) 上限应返回业务码而非 HTTP 500
        String overflow = postAs(biz, "/api/settle/customer-save", detailBody("2026-12-01", "2026-12-01",
                List.of(line(PK1, 1, 100, "99999999999999999.99"))));
        assertThat(code(overflow)).isEqualTo("STL-0005");
        // C-35: 存量同月两期不同系数聚合 → coef 为 null, calc.finalAmount 与 line.finalAmount 一致
        long p1 = insertLegacyPeriod(9102, "2026-12", "2026-12-01", "2026-12-10", "80.00",
                "detail", "2026-12-01 09:00");
        insertLegacyPeriodLine(p1, combo, PK1, "标注", "1", "100", "100", "80", "0", "80", 0);
        long p2 = insertLegacyPeriod(9102, "2026-12", "2026-12-11", "2026-12-20", "100.00",
                "detail", "2026-12-11 09:00");
        insertLegacyPeriodLine(p2, combo, PK1, "标注", "1", "100", "100", "100", "0", "100", 0);
        Map<String, Object> view = monthView(biz, CODE, "2026-12");
        Map<String, Object> line0 = linesOf(view).get(0);
        Map<String, Object> calc0 = (Map<String, Object>) line0.get("calc");
        assertThat(view).containsEntry("total", "180.00");
        assertThat(line0).containsEntry("amount", "200.00").containsEntry("coef", null)
                .containsEntry("finalAmount", "180.00");
        assertThat(calc0).containsEntry("coef", null).containsEntry("scaledPreRound", "180.00")
                .containsEntry("roundedAmount", "180.00").containsEntry("finalAmount", "180.00");
    }

    private Map<String, Object> detailBody(String startOn, String endOn,
            List<Map<String, Object>> lines) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", CODE);
        body.put("month", "2026-12");
        body.put("startOn", startOn);
        body.put("endOn", endOn);
        body.put("lines", lines);
        return body;
    }

    private static Map<String, Object> line(String pricingKey, Object qty, Object coef, Object bonus) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("pricingKey", pricingKey);
        line.put("qty", qty);
        line.put("coef", coef);
        if (bonus != null) {
            line.put("bonus", bonus);
        }
        return line;
    }
}
