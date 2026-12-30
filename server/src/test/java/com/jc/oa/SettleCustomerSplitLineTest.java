package com.jc.oa;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 同一客户计价项多行结算验收 (ticket 08): 同项多条明细独立保存/回显/更正 (行 id 身份),
 * 逐行按金额规范计算后相加, 旧单行记录可正常回显更正, 含税总额不叠加/不推导明细.
 */
@SuppressWarnings("unchecked")
class SettleCustomerSplitLineTest extends SettleCustomerPeriodTestSupport {

    private static final String CODE = "PRJ-SPLIT-08";
    private static final String NAME = "分行结算项目";

    /** 客户计价行不在 SettleTestSupport 公共清理表内, 本类自清防止同 JVM 其它用例串模板 */
    @BeforeEach
    void cleanSplitPricingBefore() {
        jdbc.update("delete from prj_customer_pricing where project_id between 9100 and 9199");
    }

    @AfterEach
    void cleanSplitPricingAfter() {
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

    private static Map<String, Object> line(long cpId, Object ar, Object qty, String remark) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("customerPricingId", String.valueOf(cpId));
        line.put("ar", ar);
        line.put("qty", qty);
        line.put("remark", remark);
        return line;
    }

    private static Map<String, Object> lineWithId(Object id, long cpId, Object ar, Object qty,
            String remark) {
        Map<String, Object> line = line(cpId, ar, qty, remark);
        line.put("id", id);
        return line;
    }

    private static List<Map<String, Object>> linesOfPeriod(Map<String, Object> view) {
        return periodLinesOf(periodsOf(view).get(0));
    }

    private static List<Map<String, Object>> withIds(List<Map<String, Object>> lines,
            List<Object> ids) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            Map<String, Object> copy = new LinkedHashMap<>(lines.get(i));
            copy.put("id", ids.get(i));
            out.add(copy);
        }
        return out;
    }

    @Test
    void samePricingRowSavesTwoIndependentLinesWithPerRowAmounts() {
        long cpId = seedPricingRow("10");
        String biz = bizCookie();
        String body = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, 10, 300, "第一批"), line(cpId, 12, 500, "第二批")));
        assertThat(code(body)).as(body).isEqualTo("OK");
        Map<String, Object> view = dataOf(body);
        assertThat(view).containsEntry("total", "9000.00").containsEntry("exists", true)
                .containsEntry("entered", true);
        Map<String, Object> period = periodsOf(view).get(0);
        assertThat(period).containsEntry("amount", "9000.00").containsEntry("lineCount", 2);
        List<Map<String, Object>> lines = periodLinesOf(period);
        assertThat(lines).hasSize(2);
        assertThat(lines).extracting(l -> l.get("customerPricingId"))
                .containsOnly(String.valueOf(cpId));
        assertThat(lines).extracting(l -> l.get("ar")).containsExactly("10", "12");
        assertThat(lines).extracting(l -> l.get("qty")).containsExactly("300", "500");
        assertThat(lines).extracting(l -> l.get("amount")).containsExactly("3000.00", "6000.00");
        assertThat(lines).extracting(l -> l.get("finalAmount")).containsExactly("3000.00", "6000.00");
        assertThat(lines).extracting(l -> l.get("remark")).containsExactly("第一批", "第二批");
        List<Object> ids = lines.stream().map(l -> l.get("id")).toList();
        assertThat(ids).doesNotContainNull().doesNotHaveDuplicates();
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and customer_pricing_id = ? and deleted = false", Integer.class, idOf(period), cpId))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("select ar_price = 10 from prj_customer_pricing where id = ?",
                Boolean.class, cpId)).isTrue();

        Map<String, Object> reread = monthView(biz, CODE, "2026-12");
        assertThat(reread).containsEntry("total", "9000.00");
        List<Map<String, Object>> reopened = linesOfPeriod(reread);
        assertThat(reopened).hasSize(2);
        assertThat(reopened).extracting(l -> l.get("id")).containsExactlyElementsOf(ids);
        assertThat(reopened).extracting(l -> l.get("ar")).containsExactly("10", "12");
        assertThat(reopened).extracting(l -> l.get("qty")).containsExactly("300", "500");
    }

    @Test
    void samePriceBatchesStayDistinctLines() {
        long cpId = seedPricingRow("10");
        String biz = bizCookie();
        String body = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, 10, 100, "批次A"), line(cpId, 10, 100, "批次B")));
        assertThat(code(body)).as(body).isEqualTo("OK");
        Map<String, Object> view = dataOf(body);
        assertThat(view).containsEntry("total", "2000.00");
        List<Map<String, Object>> lines = linesOfPeriod(view);
        assertThat(lines).hasSize(2);
        assertThat(lines).extracting(l -> l.get("id")).doesNotHaveDuplicates();
        assertThat(lines).extracting(l -> l.get("remark")).containsExactly("批次A", "批次B");
        assertThat(lines).extracting(l -> l.get("amount")).containsExactly("1000.00", "1000.00");
        Map<String, Object> reread = monthView(biz, CODE, "2026-12");
        assertThat(linesOfPeriod(reread)).hasSize(2);
    }

    @Test
    void correctingOneLineKeepsOtherLineAndLineIds() {
        long cpId = seedPricingRow("10");
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, 10, 300, "第一批"), line(cpId, 12, 500, "第二批")));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> view = dataOf(saved);
        Long periodId = idOf(periodsOf(view).get(0));
        List<Map<String, Object>> before = linesOfPeriod(view);
        Object id1 = before.get(0).get("id");
        Object id2 = before.get(1).get("id");
        String noReason = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(lineWithId(id1, cpId, 10, 350, "第一批补录"),
                        lineWithId(id2, cpId, 12, 500, "第二批")), periodId, null, null);
        assertThat(code(noReason)).isEqualTo("STL-0054");
        String corrected = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(lineWithId(id1, cpId, 10, 350, "第一批补录"),
                        lineWithId(id2, cpId, 12, 500, "第二批")), periodId, null, "补录第一批数量");
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        Map<String, Object> afterView = dataOf(corrected);
        assertThat(afterView).containsEntry("total", "9500.00");
        List<Map<String, Object>> after = linesOfPeriod(afterView);
        assertThat(after).hasSize(2);
        assertThat(after.get(0)).containsEntry("id", id1).containsEntry("qty", "350")
                .containsEntry("ar", "10").containsEntry("amount", "3500.00")
                .containsEntry("remark", "第一批补录");
        assertThat(after.get(1)).containsEntry("id", id2).containsEntry("qty", "500")
                .containsEntry("ar", "12").containsEntry("amount", "6000.00")
                .containsEntry("remark", "第二批")
                .containsEntry("queue", "Q-01").containsEntry("pricingRemark", "含返工")
                .containsEntry("customerStageName", "标注+质检")
                .containsEntry("type", "内容审核").containsEntry("unit", "条");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false", Integer.class, periodId)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = true", Integer.class, periodId)).isZero();
    }

    @Test
    void correctingSecondLineKeepsFirstLineAndLineIds() {
        long cpId = seedPricingRow("10");
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, 10, 300, "第一批"), line(cpId, 12, 500, "第二批")));
        Map<String, Object> view = dataOf(saved);
        Long periodId = idOf(periodsOf(view).get(0));
        List<Map<String, Object>> before = linesOfPeriod(view);
        Object id1 = before.get(0).get("id");
        Object id2 = before.get(1).get("id");
        String second = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(lineWithId(id1, cpId, 10, 300, "第一批"),
                        lineWithId(id2, cpId, 13, 500, "第二批改价")), periodId, null, "第二批改价");
        assertThat(code(second)).as(second).isEqualTo("OK");
        Map<String, Object> secondView = dataOf(second);
        assertThat(secondView).containsEntry("total", "9500.00");
        List<Map<String, Object>> secondLines = linesOfPeriod(secondView);
        assertThat(secondLines.get(0)).containsEntry("id", id1).containsEntry("ar", "10")
                .containsEntry("amount", "3000.00");
        assertThat(secondLines.get(1)).containsEntry("id", id2).containsEntry("ar", "13")
                .containsEntry("amount", "6500.00");
    }

    @Test
    void legacySingleLineRecordEchoesAndNoIdCorrectionCreatesNewLine() {
        long cpId = seedPricingRow("10");
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, 10, 100, "")));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> view = dataOf(saved);
        Long periodId = idOf(periodsOf(view).get(0));
        List<Map<String, Object>> lines = linesOfPeriod(view);
        assertThat(lines).hasSize(1);
        Object lineId = lines.get(0).get("id");
        assertThat(lineId).isNotNull();

        // 不带行 id 更正: 一律按新建行写入, 旧行逻辑删除
        String noId = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, 10, 120, "无标识更正")), periodId, null, "数量更正");
        assertThat(code(noId)).as(noId).isEqualTo("OK");
        Map<String, Object> noIdView = dataOf(noId);
        assertThat(noIdView).containsEntry("total", "1200.00");
        List<Map<String, Object>> after = linesOfPeriod(noIdView);
        assertThat(after).hasSize(1);
        Object newLineId = after.get(0).get("id");
        assertThat(newLineId).isNotEqualTo(lineId);
        assertThat(after.get(0)).containsEntry("qty", "120").containsEntry("remark", "无标识更正");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false", Integer.class, periodId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select deleted from settle_customer_line where id = ?",
                Boolean.class, Long.parseLong(String.valueOf(lineId)))).isTrue();

        // 带行 id 更正: 同 id 原位更新
        String withId = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(lineWithId(newLineId, cpId, 10, 130, "新端更正")), periodId, null, "数量更正");
        assertThat(code(withId)).as(withId).isEqualTo("OK");
        List<Map<String, Object>> after2 = linesOfPeriod(dataOf(withId));
        assertThat(after2).hasSize(1);
        assertThat(after2.get(0)).containsEntry("id", newLineId).containsEntry("qty", "130");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false", Integer.class, periodId)).isEqualTo(1);
    }

    @Test
    void invalidOrDuplicateLineIdsRejectedWithoutMutation() {
        long cpId = seedPricingRow("10");
        String biz = bizCookie();
        String saved = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(line(cpId, 10, 100, ""), line(cpId, 12, 200, "")));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> view = dataOf(saved);
        Long periodId = idOf(periodsOf(view).get(0));
        Object id1 = linesOfPeriod(view).get(0).get("id");

        String wrongId = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(lineWithId(999999, cpId, 10, 50, ""), lineWithId(id1, cpId, 12, 200, "")),
                periodId, null, "错行 id");
        assertThat(code(wrongId)).isEqualTo("STL-0005");
        String dupId = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(lineWithId(id1, cpId, 10, 50, ""), lineWithId(id1, cpId, 12, 200, "")),
                periodId, null, "重复 id");
        assertThat(code(dupId)).isEqualTo("STL-0005");
        Long otherCp = jdbc.queryForObject("""
                insert into prj_customer_pricing (project_id, customer_stage_id, data_type, unit,
                    queue, remark, ar_price, sort_no)
                values (9102, 9202, '语音采集', '小时', '', '', 5, 1)
                returning id
                """, Long.class);
        String wrongOwner = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(lineWithId(id1, otherCp, 5, 10, "串项")), periodId, null, "行归属不符");
        assertThat(code(wrongOwner)).isEqualTo("STL-0005");
        Map<String, Object> intact = monthView(biz, CODE, "2026-12");
        assertThat(intact).containsEntry("total", "3400.00");
        assertThat(linesOfPeriod(intact)).hasSize(2);
        assertThat(jdbc.queryForObject("select version from settle_customer where id = ?",
                Integer.class, periodId)).isEqualTo(1);
    }

    @Test
    void grossModeNeverAddsOrDerivesDetailLines() {
        long cpId = seedPricingRow("10");
        String biz = bizCookie();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", CODE);
        body.put("month", "2026-12");
        body.put("startOn", "2026-12-01");
        body.put("endOn", "2026-12-31");
        body.put("mode", "gross");
        body.put("grossTotal", "1000.00");
        body.put("lines", List.of(line(cpId, 10, 300, "第一批"), line(cpId, 12, 500, "第二批")));
        String saved = postAs(biz, SAVE_URL, body);
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> view = dataOf(saved);
        assertThat(view).containsEntry("total", "1000.00");
        Map<String, Object> period = periodsOf(view).get(0);
        assertThat(period).containsEntry("mode", "gross").containsEntry("lineCount", 0)
                .containsEntry("amount", "1000.00");
        assertThat(periodLinesOf(period)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ?",
                Integer.class, idOf(period))).isZero();
    }
}
