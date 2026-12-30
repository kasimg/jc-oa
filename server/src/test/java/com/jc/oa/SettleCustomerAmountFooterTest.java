package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户结算金额回归 (ticket 11 / ADR 0005): 逐行未提前舍入量价乘积乘系数取分 + 取分奖惩后相加;
 * 同项多行与保存/重开结果一致.
 */
@SuppressWarnings("unchecked")
class SettleCustomerAmountFooterTest extends SettleCustomerPeriodTestSupport {

    private static final String CODE = "PRJ-AMOUNT-11";
    private static final String NAME = "金额合计项目";

    @BeforeEach
    void cleanPricingBefore() {
        jdbc.update("delete from prj_customer_pricing where project_id between 9100 and 9199");
    }

    @AfterEach
    void cleanPricingAfter() {
        jdbc.update("delete from prj_customer_pricing where project_id between 9100 and 9199");
    }

    private long seedPricingRow(String ar) {
        fixtureProject(9102, CODE, NAME);
        return jdbc.queryForObject("""
                insert into prj_customer_pricing (project_id, customer_stage_id, data_type, unit,
                    queue, remark, ar_price, sort_no)
                values (9102, 9201, '内容审核', '条', 'Q-01', '含返工', ?::numeric, 0)
                returning id
                """, Long.class, ar);
    }

    private static Map<String, Object> line(long cpId, String ar, int qty, int coef, String remark) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("customerPricingId", String.valueOf(cpId));
        line.put("ar", ar);
        line.put("qty", qty);
        line.put("coef", coef);
        line.put("remark", remark);
        return line;
    }

    private static List<Map<String, Object>> linesOfView(Map<String, Object> view) {
        return periodLinesOf(periodsOf(view).get(0));
    }

    private void assertLines(Map<String, Object> view, String amount, String finalAmount, int count) {
        List<Map<String, Object>> lines = linesOfView(view);
        assertThat(lines).hasSize(count);
        assertThat(lines).extracting(l -> l.get("amount")).containsOnly(amount);
        assertThat(lines).extracting(l -> l.get("finalAmount")).containsOnly(finalAmount);
    }

    @Test
    void splitLinesEachOneAt1005Total202AndReopenMatches() {
        long cpId = seedPricingRow("1.0050");
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, "1.0050", 1, 100, "批次A"),
                        line(cpId, "1.0050", 1, 100, "批次B")));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> view = dataOf(saved);
        assertThat(view).containsEntry("total", "2.02");
        assertLines(view, "1.005", "1.01", 2);

        Map<String, Object> reread = monthView(biz, CODE, "2026-12");
        assertThat(reread).containsEntry("total", "2.02");
        assertLines(reread, "1.005", "1.01", 2);
    }

    @Test
    void singleLineOneAt1005Coef50Final050AndReopenMatches() {
        long cpId = seedPricingRow("1.0050");
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, "1.0050", 1, 50, "五折")));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> view = dataOf(saved);
        assertThat(view).containsEntry("total", "0.50");
        Map<String, Object> row = linesOfView(view).get(0);
        assertThat(row).containsEntry("amount", "1.005").containsEntry("finalAmount", "0.50");
        assertThat((Map<String, Object>) row.get("calc"))
                .containsEntry("rawProduct", "1.0050").containsEntry("scaledPreRound", "0.5025")
                .containsEntry("roundedAmount", "0.50").containsEntry("finalAmount", "0.50");

        Map<String, Object> reread = monthView(biz, CODE, "2026-12");
        assertThat(reread).containsEntry("total", "0.50");
        assertThat(linesOfView(reread).get(0)).containsEntry("amount", "1.005")
                .containsEntry("coef", 50).containsEntry("finalAmount", "0.50");
    }
}
