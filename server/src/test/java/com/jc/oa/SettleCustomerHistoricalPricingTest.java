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
 * 历史计价保留与补充明细验收 (ticket 09): 新录入仅可用计价项; 更正保留原行条件/价格/依据,
 * 可显式补入停用项不重新启用配置; 手动改价; 只保存主动录入行; 行身份稳定且防跨项目混入.
 */
@SuppressWarnings("unchecked")
class SettleCustomerHistoricalPricingTest extends SettleCustomerPeriodTestSupport {

    private static final String CODE = "PRJ-HIST-09";
    private static final String NAME = "历史计价项目";
    private static final String CODE_B = "PRJ-HIST-09B";
    private static final String NAME_B = "他项目";

    @BeforeEach
    void cleanPricingBefore() {
        jdbc.update("delete from prj_customer_pricing where project_id between 9100 and 9199");
    }

    @AfterEach
    void cleanPricingAfter() {
        jdbc.update("delete from prj_customer_pricing where project_id between 9100 and 9199");
    }

    private long seedPricing(long projectId, long cpId, long csId, String type, String unit,
            String queue, String remark, String ar, int sortNo, boolean disabled) {
        jdbc.update("""
                insert into prj_customer_pricing (id, project_id, customer_stage_id, data_type, unit,
                    queue, remark, ar_price, sort_no, disabled)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?, ?, ?, ?, ?, ?::numeric, ?, ?)
                """, cpId, projectId, csId, type, unit, queue, remark, ar, sortNo, disabled);
        return cpId;
    }

    private void seedDetail(long projectId, long cpId, String stage, String type, String unit,
            String queue, String remark) {
        jdbc.update("""
                insert into prj_pricing (project_id, customer_pricing_id, data_type, unit, stage, queue,
                    remark, sort_no)
                values (?, ?, ?, ?, ?, ?, ?, 0)
                """, projectId, cpId, type, unit, stage, queue, remark);
    }

    private void seedHistoricalProject() {
        fixtureProject(9102, CODE, NAME);
        seedPricing(9102, 9301, 9201, "内容审核", "条", "Q-01", "含返工", "10", 0, false);
        seedPricing(9102, 9302, 9201, "语音采集", "小时", "Q-02", "夜间", "5", 1, true);
        seedDetail(9102, 9301, "标注", "内容审核", "条", "Q-01", "含返工");
        seedDetail(9102, 9302, "采集", "语音采集", "小时", "Q-02", "夜间");
    }

    private void seedTwoProjects() {
        fixtureProject(9102, CODE, NAME);
        fixtureProject(9103, CODE_B, NAME_B);
        seedPricing(9102, 9311, 9201, "内容审核", "条", "Q-01", "含返工", "10", 0, false);
        seedPricing(9102, 9312, 9201, "语音采集", "小时", "Q-02", "夜间", "5", 1, false);
        seedPricing(9103, 9399, 9201, "其他项目", "件", "", "", "3", 0, false);
    }

    private static Map<String, Object> newLine(long cpId, Object ar, Object qty, String remark) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("customerPricingId", String.valueOf(cpId));
        line.put("ar", ar);
        line.put("qty", qty);
        line.put("remark", remark);
        return line;
    }

    private static Map<String, Object> oldLine(Map<String, Object> stored, Object ar, Object qty) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("id", stored.get("id"));
        line.put("customerPricingId", stored.get("customerPricingId"));
        line.put("pricingKey", stored.get("pricingKey"));
        line.put("ar", ar);
        line.put("qty", qty);
        line.put("coef", stored.get("coef"));
        line.put("bonus", stored.get("bonus"));
        line.put("remark", stored.get("remark"));
        return line;
    }

    private static List<Map<String, Object>> storedLines(Map<String, Object> view) {
        return periodLinesOf(periodsOf(view).get(0));
    }

    private static Map<String, Object> optionOf(Map<String, Object> view, String cpId) {
        List<Map<String, Object>> options = (List<Map<String, Object>>) view.get("pricingOptions");
        return options.stream().filter(o -> cpId.equals(o.get("customerPricingId")))
                .findFirst().orElseThrow();
    }

    private String save(String biz, List<Map<String, Object>> lines, Long periodId, String reason) {
        return savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31", lines, periodId,
                null, reason);
    }

    private static void assertKeptOldLine(Map<String, Object> kept, Map<String, Object> old) {
        assertThat(kept).containsEntry("id", old.get("id"))
                .containsEntry("customerPricingId", "9301")
                .containsEntry("pricingKey", old.get("pricingKey"))
                .containsEntry("stage", "标注").containsEntry("type", "内容审核")
                .containsEntry("unit", "条").containsEntry("queue", "Q-01")
                .containsEntry("pricingRemark", "含返工").containsEntry("customerStageId", "9201")
                .containsEntry("customerStageName", "标注+质检")
                .containsEntry("ar", "10").containsEntry("qty", "100").containsEntry("amount", "1000.00");
    }

    private static void assertAddedHistoricalLine(Map<String, Object> added) {
        assertThat(added).containsEntry("customerPricingId", "9302").containsEntry("stage", "采集")
                .containsEntry("type", "语音采集").containsEntry("unit", "小时")
                .containsEntry("queue", "Q-02").containsEntry("pricingRemark", "夜间")
                .containsEntry("ar", "5").containsEntry("qty", "20").containsEntry("amount", "100.00");
    }

    private void assertRereadAndConfigUnchanged(String biz, Object oldId) {
        Map<String, Object> reread = monthView(biz, CODE, "2026-12");
        assertThat(reread).containsEntry("total", "1100.00");
        List<Map<String, Object>> reopened = storedLines(reread);
        assertThat(reopened).hasSize(2);
        assertThat(reopened.get(0)).containsEntry("id", oldId)
                .containsEntry("ar", "10").containsEntry("qty", "100")
                .containsEntry("stage", "标注").containsEntry("queue", "Q-01")
                .containsEntry("pricingRemark", "含返工");
        assertThat(linesOf(reread)).hasSize(2);
        assertThat(linesOf(reread).get(0)).containsEntry("customerPricingId", "9301")
                .containsEntry("ar", "10").containsEntry("queue", "Q-01").containsEntry("pricingRemark", "含返工");
        assertThat(jdbc.queryForObject("select disabled from prj_customer_pricing where id = 9302",
                Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject("select disabled from prj_customer_pricing where id = 9301",
                Boolean.class)).isTrue();
        Map<String, Object> next = monthView(biz, CODE, "2026-11");
        assertThat(linesOf(next)).isEmpty();
        assertThat(optionOf(next, "9302")).containsEntry("disabled", true).containsEntry("available", false);
    }

    @Test
    void newEntryOffersEnabledOnlyAndRejectsDisabledItem() {
        seedHistoricalProject();
        String biz = bizCookie();
        Map<String, Object> fresh = monthView(biz, CODE, "2026-12");
        assertThat(linesOf(fresh)).extracting(l -> l.get("customerPricingId")).containsExactly("9301");
        assertThat(optionOf(fresh, "9301")).containsEntry("disabled", false)
                .containsEntry("ar", "10").containsEntry("available", true);
        assertThat(optionOf(fresh, "9302")).containsEntry("disabled", true)
                .containsEntry("ar", "5").containsEntry("available", false);
        String disabledNew = savePeriod(biz, CODE, "2026-12", "2026-12-01", "2026-12-31",
                List.of(newLine(9302, 5, 20, "新录停用项")));
        assertThat(code(disabledNew)).as(disabledNew).isEqualTo("STL-0005");
        assertThat(monthView(biz, CODE, "2026-12")).containsEntry("exists", false);
    }

    @Test
    void correctionKeepsOldLineConditionsAndAddsDisabledHistoricalItem() {
        seedHistoricalProject();
        String biz = bizCookie();
        String saved = save(biz, List.of(newLine(9301, 10, 100, "")), null, null);
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> savedView = dataOf(saved);
        Long periodId = idOf(periodsOf(savedView).get(0));
        Map<String, Object> old = storedLines(savedView).get(0);
        jdbc.update("update prj_customer_pricing set ar_price = 12, queue = 'Q-改', remark = '备注改', "
                + "disabled = true where id = 9301");
        jdbc.update("update prj_pricing set stage = '新环节' where project_id = 9102 "
                + "and customer_pricing_id = 9301");
        List<Map<String, Object>> lines =
                List.of(oldLine(old, 10, 100), newLine(9302, 5, 20, "补录历史工作"));
        assertThat(code(save(biz, lines, periodId, null))).isEqualTo("STL-0054");
        String corrected = save(biz, lines, periodId, "补录历史工作");
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        Map<String, Object> cv = dataOf(corrected);
        assertThat(cv).containsEntry("total", "1100.00");
        List<Map<String, Object>> result = storedLines(cv);
        assertThat(result).hasSize(2);
        assertKeptOldLine(result.get(0), old);
        assertAddedHistoricalLine(result.get(1));
        assertRereadAndConfigUnchanged(biz, old.get("id"));
    }

    @Test
    void splitLineCorrectionKeepsOldLineConditionsAndNewLineUsesCurrentConditions() {
        seedHistoricalProject();
        String biz = bizCookie();
        String saved = save(biz, List.of(newLine(9301, 10, 100, "第一批")), null, null);
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> savedView = dataOf(saved);
        Long periodId = idOf(periodsOf(savedView).get(0));
        Map<String, Object> old = storedLines(savedView).get(0);
        jdbc.update("update prj_customer_pricing set queue = 'Q-新', remark = '备注新' where id = 9301");
        jdbc.update("update prj_pricing set queue = 'Q-新', remark = '备注新' where project_id = 9102 "
                + "and customer_pricing_id = 9301");
        Map<String, Object> split = newLine(9301, 12, 50, "第二批");
        split.put("pricingKey", old.get("pricingKey"));
        String corrected = save(biz, List.of(oldLine(old, 10, 100), split), periodId, "补录第二批");
        assertThat(code(corrected)).as(corrected).isEqualTo("OK");
        Map<String, Object> cv = dataOf(corrected);
        assertThat(cv).containsEntry("total", "1600.00");
        List<Map<String, Object>> lines = storedLines(cv);
        assertThat(lines).hasSize(2);
        assertKeptOldLine(lines.get(0), old);
        assertThat(lines.get(1)).containsEntry("customerPricingId", "9301")
                .containsEntry("pricingKey", pricingKey("9201", "内容审核", "条", "Q-新", "备注新"))
                .containsEntry("stage", "标注").containsEntry("type", "内容审核")
                .containsEntry("unit", "条").containsEntry("queue", "Q-新")
                .containsEntry("pricingRemark", "备注新").containsEntry("customerStageId", "9201")
                .containsEntry("customerStageName", "标注+质检")
                .containsEntry("ar", "12").containsEntry("qty", "50").containsEntry("amount", "600.00");
        assertThat(jdbc.queryForMap("select queue, remark from prj_customer_pricing where id = 9301"))
                .containsEntry("queue", "Q-新").containsEntry("remark", "备注新");
        assertThat(jdbc.queryForMap("select queue, remark from prj_pricing where project_id = 9102 "
                + "and customer_pricing_id = 9301 and deleted = false"))
                .containsEntry("queue", "Q-新").containsEntry("remark", "备注新");
    }

    @Test
    void onlyActiveLinesSavedAndManualPriceChange() {
        seedTwoProjects();
        String biz = bizCookie();
        String saved = save(biz, List.of(newLine(9311, 10, 100, "")), null, null);
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        Map<String, Object> sv = dataOf(saved);
        Long periodId = idOf(periodsOf(sv).get(0));
        assertThat(storedLines(sv)).hasSize(1);
        assertThat(storedLines(sv).get(0)).containsEntry("customerPricingId", "9311")
                .containsEntry("qty", "100");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false", Integer.class, periodId)).isEqualTo(1);
        Map<String, Object> old = storedLines(sv).get(0);
        String changed = save(biz, List.of(oldLine(old, 11, 100)), periodId, "经办人明确改价");
        assertThat(code(changed)).as(changed).isEqualTo("OK");
        Map<String, Object> pv = dataOf(changed);
        assertThat(pv).containsEntry("total", "1100.00");
        assertThat(storedLines(pv).get(0)).containsEntry("id", old.get("id"))
                .containsEntry("ar", "11").containsEntry("amount", "1100.00");
    }

    @Test
    void repeatedBatchesKeepIdsAndReopenSaveIsIdempotent() {
        seedTwoProjects();
        String biz = bizCookie();
        Map<String, Object> sv = dataOf(save(biz, List.of(newLine(9311, 10, 100, "")), null, null));
        Long periodId = idOf(periodsOf(sv).get(0));
        Map<String, Object> old = storedLines(sv).get(0);
        String batches = save(biz, List.of(oldLine(old, 11, 100),
                newLine(9312, 5, 20, "批次A"), newLine(9312, 5, 10, "批次B")),
                periodId, "补录两批");
        assertThat(code(batches)).as(batches).isEqualTo("OK");
        Map<String, Object> bv = dataOf(batches);
        assertThat(bv).containsEntry("total", "1250.00");
        List<Map<String, Object>> three = storedLines(bv);
        assertThat(three).hasSize(3);
        assertThat(three).extracting(l -> l.get("remark")).containsExactly("", "批次A", "批次B");
        assertThat(three.stream().map(l -> l.get("id")).distinct().count()).isEqualTo(3);
        List<Map<String, Object>> keep = new ArrayList<>();
        for (Map<String, Object> line : three) {
            keep.add(oldLine(line, line.get("ar"), line.get("qty")));
        }
        Integer version = jdbc.queryForObject("select version from settle_customer where id = ?",
                Integer.class, periodId);
        String resaved = save(biz, keep, periodId, null);
        assertThat(code(resaved)).as(resaved).isEqualTo("OK");
        Map<String, Object> rv = dataOf(resaved);
        assertThat(rv).containsEntry("total", "1250.00");
        assertThat(storedLines(rv)).extracting(l -> l.get("id"))
                .containsExactlyElementsOf(three.stream().map(l -> l.get("id")).toList());
        assertThat(jdbc.queryForObject("select version from settle_customer where id = ?",
                Integer.class, periodId)).isEqualTo(version);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line where customer_id = ? "
                + "and deleted = false", Integer.class, periodId)).isEqualTo(3);
    }

    @Test
    void crossProjectPricingRejectedWithoutMutation() {
        seedTwoProjects();
        String biz = bizCookie();
        Map<String, Object> sv = dataOf(save(biz, List.of(newLine(9311, 10, 100, "")), null, null));
        Long periodId = idOf(periodsOf(sv).get(0));
        Map<String, Object> old = storedLines(sv).get(0);
        String cross = save(biz, List.of(oldLine(old, 10, 100), newLine(9399, 3, 10, "串项目")),
                periodId, "串项目");
        assertThat(code(cross)).isEqualTo("STL-0005");
        String crossNew = savePeriod(biz, CODE, "2026-09", "2026-09-01", "2026-09-30",
                List.of(newLine(9399, 3, 10, "串项目")));
        assertThat(code(crossNew)).isEqualTo("STL-0005");
        Map<String, Object> intact = monthView(biz, CODE, "2026-12");
        assertThat(intact).containsEntry("total", "1000.00");
        assertThat(storedLines(intact)).hasSize(1);
        assertThat(monthView(biz, CODE, "2026-09")).containsEntry("exists", false);
    }
}
