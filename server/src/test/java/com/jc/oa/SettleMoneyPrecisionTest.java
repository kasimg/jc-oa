package com.jc.oa;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 金额精度与计算依据验收 (ADR 0005 / 票 01 算例 P01-P04):
 * 客户结算逐行 qty×ar HALF_UP 到分后合计; 供应商结算保留未舍入乘积, 乘系数 HALF_UP 取分再加奖惩;
 * 接口十进制字符串; 关键公式落库规则版本/输入/舍入前后/人工覆盖/最终金额; 历史确认金额不按新规则重写。
 */
@SuppressWarnings("unchecked")
class SettleMoneyPrecisionTest extends SettleCustomerPeriodTestSupport {

    private static final String SAVE_URL = "/api/settle/customer-save";
    private static final String CUST_CODE = "PRJ-MONEY";
    private static final String CUST_NAME = "金额精度项目";
    private static final String SUP_CODE = "PRJ-MONEY-S";
    private static final String PK1 = pricingKey("9201", "内容审核", "条", "Q-01", "含返工");
    private static final String PK2 = pricingKey("9202", "语音采集", "小时", "", "夜间");

    @Test
    void p01UnitPriceFourDecimalsNotRoundedBeforeMultiply() {
        fixtureProject(9102, CUST_CODE, CUST_NAME);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "0.0055", "Q-01", "含返工");
        String body = postAs(bizCookie(), SAVE_URL, Map.of("project", CUST_CODE, "month", "2026-12",
                "startOn", "2026-12-01", "endOn", "2026-12-07",
                "lines", List.of(Map.of("pricingKey", PK1, "ar", "0.0055", "qty", "1000"))));
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> view = dataOf(body);
        assertThat(view).containsEntry("total", "5.50");
        Map<String, Object> line = linesOf(view).get(0);
        assertThat(line).containsEntry("ar", "0.0055").containsEntry("qty", "1000")
                .containsEntry("amount", "5.50");
        Map<String, Object> calc = (Map<String, Object>) line.get("calc");
        assertThat(calc).containsEntry("ruleVersion", "MONEY_RULE_V1")
                .containsEntry("rawProduct", "5.5000").containsEntry("roundedAmount", "5.50")
                .containsEntry("finalAmount", "5.50");
        assertThat(jdbc.queryForObject(
                "select amount_total::text from settle_customer where deleted = false", String.class))
                .isEqualTo("5.50");
        BigDecimal ar = jdbc.queryForObject("select ar_price from settle_customer_line "
                + "where deleted = false limit 1", BigDecimal.class);
        assertThat(ar).isEqualByComparingTo("0.0055");
    }

    @Test
    void p03CustomerLinesRoundedPerLineThenSummed() {
        fixtureProject(9102, CUST_CODE, CUST_NAME);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "1.0050", "Q-01", "含返工");
        insertCustomerCombo(9102, "语音采集", "小时", "采集", "1.0050", "", "夜间");
        String body = postAs(bizCookie(), SAVE_URL, Map.of("project", CUST_CODE, "month", "2026-12",
                "startOn", "2026-12-01", "endOn", "2026-12-07",
                "lines", List.of(
                        Map.of("pricingKey", PK1, "ar", "1.0050", "qty", "1"),
                        Map.of("pricingKey", PK2, "ar", "1.0050", "qty", "1"))));
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> view = dataOf(body);
        List<Map<String, Object>> lines = linesOf(view);
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0)).containsEntry("amount", "1.005");
        assertThat(lines.get(1)).containsEntry("amount", "1.005");
        assertThat(view).containsEntry("total", "2.02");
        assertThat(jdbc.queryForObject(
                "select amount_total::text from settle_customer where deleted = false", String.class))
                .isEqualTo("2.02");
    }

    @Test
    void p05CustomerSingleRoundingMatchesSupplierAndKeepsHistoricalFinalAmount() {
        fixtureProject(9102, CUST_CODE, CUST_NAME);
        insertCustomerCombo(9102, "内容审核", "条", "标注", "1.0050", "Q-01", "含返工");
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("pricingKey", PK1);
        line.put("ar", "1.0050");
        line.put("qty", "1");
        line.put("coef", 50);
        line.put("bonus", 0);
        String body = postAs(bizCookie(), SAVE_URL, Map.of("project", CUST_CODE, "month", "2026-12",
                "startOn", "2026-12-01", "endOn", "2026-12-07", "lines", List.of(line)));
        assertThat(code(body)).as(body).isEqualTo("OK");
        Map<String, Object> view = dataOf(body);
        assertThat(view).containsEntry("total", "0.50");
        Map<String, Object> row = linesOf(view).get(0);
        assertThat(row).containsEntry("amount", "1.005").containsEntry("finalAmount", "0.50");
        Map<String, Object> calc = (Map<String, Object>) row.get("calc");
        assertThat(calc).containsEntry("ruleVersion", "MONEY_RULE_V1")
                .containsEntry("rawProduct", "1.0050").containsEntry("scaledPreRound", "0.5025")
                .containsEntry("roundedAmount", "0.50").containsEntry("finalAmount", "0.50");
        assertThat(jdbc.queryForObject("select amount::text from settle_customer_line "
                + "where deleted = false", String.class)).isEqualTo("1.005000000000");
        jdbc.update("update settle_customer_line set final_amount = 0.51, amount = 1.01, "
                + "rule_version = 'MONEY_V0' where deleted = false");
        Map<String, Object> reread = rowsOf(getAs(bizCookie(),
                "/api/settleCustomer?project=" + CUST_CODE + "&month=2026-12"));
        Map<String, Object> old = linesOf(reread).get(0);
        assertThat(old).containsEntry("finalAmount", "0.51").containsEntry("amount", "1.01");
        assertThat(periodLinesOf(periodsOf(reread).get(0)).get(0))
                .containsEntry("finalAmount", "0.51");
    }

    @Test
    void p02SupplierKeepsUnroundedProductBeforeCoefRounding() {
        supplierFixture();
        String out = post("/api/settle/create", createBody(
                "PRJ-MONEY-S", line("语音转写", "1", "1.0050", "", "50", "0", false)));
        assertThat(code(out)).isEqualTo("OK");
        Map<String, Object> row = dataOf(out);
        Map<String, Object> line = ((List<Map<String, Object>>) row.get("lines")).get(0);
        assertThat(line).containsEntry("qty", "1").containsEntry("price", "1.005")
                .containsEntry("amount", "1.0050").containsEntry("coef", 50)
                .containsEntry("finalAmount", "0.50");
        Map<String, Object> calc = (Map<String, Object>) line.get("calc");
        assertThat(calc).containsEntry("ruleVersion", "MONEY_RULE_V1")
                .containsEntry("qty", "1").containsEntry("price", "1.0050")
                .containsEntry("rawProduct", "1.0050").containsEntry("scaledPreRound", "0.5025")
                .containsEntry("roundedAmount", "0.50").containsEntry("manualOverride", false)
                .containsEntry("manualAdjustment", "0.00").containsEntry("finalAmount", "0.50");
        assertThat(jdbc.queryForObject("select amount_total::text from settle_apply where code = ?",
                String.class, (String) row.get("id"))).isEqualTo("0.50");
        BigDecimal raw = jdbc.queryForObject("select amount from settle_apply_line where apply_id = "
                + "(select id from settle_apply where code = ?)", BigDecimal.class, row.get("id"));
        assertThat(raw).isEqualByComparingTo("1.0050");
    }

    @Test
    void p02IgnoresClientAutoRoundedAmountWhenNotManuallyConfirmed() {
        supplierFixture();
        // 前端自动金额可能提前舍入 (1.0050 → 1.01); amountEdited=false 时服务端必须按 qty×price 重算
        String out = post("/api/settle/create", createBody(
                "PRJ-MONEY-S", line("语音转写", "1", "1.0050", "1.01", "50", "0", false)));
        assertThat(code(out)).isEqualTo("OK");
        Map<String, Object> row = dataOf(out);
        Map<String, Object> line = ((List<Map<String, Object>>) row.get("lines")).get(0);
        assertThat(line).containsEntry("amount", "1.0050").containsEntry("finalAmount", "0.50");
        assertThat(jdbc.queryForObject("select amount_total::text from settle_apply where code = ?",
                String.class, (String) row.get("id"))).isEqualTo("0.50");
    }

    @Test
    void p04ManualOverrideCoefRoundingBonusAndTraceability() {
        supplierFixture();
        String out = post("/api/settle/create", createBody(
                "PRJ-MONEY-S", line("语音转写", "1", "1.0000", "10.01", "50", "-0.20", true)));
        assertThat(code(out)).isEqualTo("OK");
        Map<String, Object> row = dataOf(out);
        Map<String, Object> line = ((List<Map<String, Object>>) row.get("lines")).get(0);
        assertThat(line).containsEntry("amount", "10.01").containsEntry("amountEdited", true)
                .containsEntry("bonus", "-0.20").containsEntry("finalAmount", "4.81");
        Map<String, Object> calc = (Map<String, Object>) line.get("calc");
        assertThat(calc).containsEntry("ruleVersion", "MONEY_RULE_V1")
                .containsEntry("amountOverride", "10.01").containsEntry("manualOverride", true)
                .containsEntry("rawProduct", "10.01").containsEntry("scaledPreRound", "5.005")
                .containsEntry("roundedAmount", "5.01").containsEntry("manualAdjustment", "-0.20")
                .containsEntry("finalAmount", "4.81");
        assertThat(jdbc.queryForObject("select amount_total::text from settle_apply where code = ?",
                String.class, (String) row.get("id"))).isEqualTo("4.81");
    }

    @Test
    void zeroQtyManualAmountStillShowsInDetail() {
        supplierFixture();
        Map<String, Object> draftLine = line("语音转写", "0", "", "50", "100", "0", true);
        String out = post("/api/settle/create", createBody("PRJ-MONEY-S", draftLine, true));
        assertThat(code(out)).isEqualTo("OK");
        String code = (String) dataOf(out).get("id");
        Map<String, Object> row = applyRow(code);
        Map<String, Object> shown = ((List<Map<String, Object>>) row.get("lines")).get(0);
        assertThat(shown).containsEntry("qty", "0").containsEntry("price", "")
                .containsEntry("amount", "50.00").containsEntry("amountEdited", true)
                .containsEntry("finalAmount", "50.00");
    }

    @Test
    void storedConfirmedAmountIsNotRewrittenByCurrentRule() {
        supplierFixture();
        long applyId = insertApply(9301, "SA-2612-M01", 9101, "金额精度供应商", 9101, "2026-12",
                5, 1, "镇江嘉创", 3, "0.50");
        // 历史确认行: 入库 final_amount=0.50 (旧规则 MONEY_V0); 输入按现行规则会算成 0.51
        jdbc.update("insert into settle_apply_line (apply_id, data_type, unit, qty, price, amount, "
                + "bonus, coef, final_amount, rule_version, amount_edited) "
                + "values (?, '语音转写', '条', 1, 1.0100, 1.01, 0, 50, 0.50, 'MONEY_V0', false)",
                applyId);
        Map<String, Object> row = applyRow("SA-2612-M01");
        Map<String, Object> line = ((List<Map<String, Object>>) row.get("lines")).get(0);
        assertThat(line).containsEntry("finalAmount", "0.50").containsEntry("amount", "1.01");
        Map<String, Object> calc = (Map<String, Object>) line.get("calc");
        assertThat(calc).containsEntry("ruleVersion", "MONEY_V0")
                .containsEntry("finalAmount", "0.50");
    }

    private void supplierFixture() {
        insertSup(9101, "金额精度供应商", "张三", "4402****9101");
        insertProject(9101, SUP_CODE, "金额精度供应商项目");
        insertSupItem(9101, 9101, "语音转写", "条", "");
    }

    private static Map<String, Object> createBody(String proj, Map<String, Object> line) {
        return createBody(proj, line, false);
    }

    private static Map<String, Object> createBody(String proj, Map<String, Object> line,
            boolean draft) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("proj", proj);
        body.put("sup", "S-9101");
        body.put("month", "2026-12");
        body.put("payMonth", "2026-12");
        body.put("payer", "镇江嘉创");
        body.put("way", "月末全付");
        body.put("note", "");
        body.put("lines", List.of(line));
        body.put("asDraft", draft);
        return body;
    }

    private static Map<String, Object> line(String type, String qty, String price, String amount,
            String coef, String bonus, boolean amountEdited) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("type", type);
        line.put("unit", "条");
        line.put("qty", qty);
        line.put("price", price);
        line.put("amount", amount);
        line.put("coef", coef);
        line.put("bonus", bonus);
        line.put("note", "");
        line.put("amountEdited", amountEdited);
        return line;
    }
}
