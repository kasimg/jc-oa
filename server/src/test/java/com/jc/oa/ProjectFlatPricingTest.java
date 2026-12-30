package com.jc.oa;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 计价配置回旧版 · 平铺写读链验收 (V306, 依据 docs/任务计划-计价配置回旧版-2026-12-16.md §3.1):
 * 多客户环节分块 / 共用字段同值 / AR/人数按行回填与旧 pricing[] 投影 / 模板自动挂 / 结构锁删行。
 */
public class ProjectFlatPricingTest extends ProjectPersonnelFixture {
    private String pool;
    private final String sfx = Long.toString(System.nanoTime(), 36);
    @BeforeEach
    void seedStubs() {
        pool = String.valueOf(personnelCustomerPool("林川"));
        jdbc.update("delete from sys_dict_data where dict_type = 'acceptStage'");
    }
    @Test
    void flatSaveExpandsBlocksSharesFieldsAndProjectsLegacy() {
        String s1 = "平标" + sfx;
        String s2 = "平检" + sfx;
        String s3 = "平复检" + sfx;
        String nameA = "平铺客户A" + sfx;
        String csA = saveStage(nameA, List.of(s1, s2));
        String csB = saveStage("平铺客户B" + sfx, List.of(s3));
        String json = createFlat("平铺冒烟项目" + sfx, List.of(csA, csB), List.of(
                row(csA, "语音转写", "条", "加急", 10, 100, 12, "备注一", List.of(
                        price(s1, 6, 30), price(s2, 4, 20))),
                row(csB, "文本情感", "张", null, 8, 50, 3, null, List.of(price(s3, 5, 1)))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertMainAndRows(json, nameA, csA, csB, s1, s2, s3);
        long pid = pidOf(read(json, "$.data.id", String.class));
        assertSharedComboRows(pid, s1, s2, s3);
        assertDefaultTemplateAttached(pid);
        assertLegacyProjection(json, s1, s3);
    }
    @Test
    void flatUpdatePreservesComboIdAndBaseDone() {
        String s1 = "保留" + sfx;
        String cs = saveStage("保留客户环节" + sfx, List.of(s1));
        String create = createFlat("保留基准项目" + sfx, List.of(cs), List.of(
                row(cs, "语音转写", "条", null, 10, 100, 12, null, List.of(price(s1, 6, 0)))));
        assertThat(read(create, "$.code", String.class)).isEqualTo("OK");
        String code = read(create, "$.data.id", String.class);
        String comboId = read(create, "$.data.pricingRows[0].stages[0].comboId", String.class);
        jdbc.update("update prj_pricing set base_done = 5 where id = ?::bigint", comboId);
        String upd = post("/api/project/update", updateFlat(code, "保留基准项目" + sfx,
                List.of(cs), List.of(row(cs, "语音转写", "条", null, 10, 100, 12, null,
                        List.of(price(s1, 7, 2))))));
        assertThat(read(upd, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(upd, "$.data.pricingRows[0].stages[0].comboId", String.class))
                .isEqualTo(comboId);
        assertThat(num(upd, "$.data.pricingRows[0].stages[0].baseDone")).isEqualTo(5.0);
        assertThat(num(upd, "$.data.pricingRows[0].stages[0].doneManual")).isEqualTo(2.0);
        assertThat(num(upd, "$.data.pricingRows[0].stages[0].done")).isEqualTo(7.0);
        assertThat(read(upd, "$.data.pricingRows[0].stages[0].ap", String.class)).isEqualTo("7");
    }
    @Test
    void flatDeleteRejectsLockedRowAndRemovesUnlockedBlock() {
        String s1 = "删行" + sfx;
        String s2 = "删块" + sfx;
        String csA = saveStage("删行客户A" + sfx, List.of(s1));
        String csB = saveStage("删块客户B" + sfx, List.of(s2));
        String create = createFlat("锁定删行项目" + sfx, List.of(csA), List.of(
                row(csA, "语音转写", "条", null, 10, 100, 12, null, List.of(price(s1, 6, 3)))));
        assertThat(read(create, "$.code", String.class)).isEqualTo("OK");
        String code = read(create, "$.data.id", String.class);
        String delLocked = post("/api/project/update", updateFlat(code, "锁定删行项目" + sfx,
                List.of(csA), List.of()));
        assertThat(read(delLocked, "$.code", String.class)).isEqualTo("PRJ-0044");
        String create2 = createFlat("解锁删块项目" + sfx, List.of(csA, csB), List.of(
                row(csA, "语音转写", "条", null, 10, 100, 12, null, List.of(price(s1, 6, 0))),
                row(csB, "文本情感", "张", null, 8, 50, 3, null, List.of(price(s2, 5, 0)))));
        assertThat(read(create2, "$.code", String.class)).isEqualTo("OK");
        String code2 = read(create2, "$.data.id", String.class);
        String upd = post("/api/project/update", updateFlat(code2, "解锁删块项目" + sfx,
                List.of(csA), List.of(row(csA, "语音转写", "条", null, 10, 100, 12, null,
                        List.of(price(s1, 6, 0))))));
        assertThat(read(upd, "$.code", String.class)).isEqualTo("OK");
        long pid = pidOf(code2);
        assertThat(activeCount("prj_pricing_line", pid, s2)).isZero();
        assertThat(activeCount("prj_pricing", pid, s2)).isZero();
    }
    @Test
    void flatDeleteRejectsSupplierMountedCombo() {
        String s1 = "挂锁" + sfx;
        String s2 = "挂锁二" + sfx;
        String csA = saveStage("挂锁客户A" + sfx, List.of(s1));
        String csB = saveStage("挂锁客户B" + sfx, List.of(s2));
        String create = createFlat("挂锁项目" + sfx, List.of(csA, csB), List.of(
                row(csA, "语音转写", "条", null, 10, 100, 12, null, List.of(price(s1, 6, 0))),
                row(csB, "文本情感", "张", null, 8, 50, 3, null, List.of(price(s2, 5, 0)))));
        assertThat(read(create, "$.code", String.class)).isEqualTo("OK");
        String code = read(create, "$.data.id", String.class);
        long pid = pidOf(code);
        Long comboId = jdbc.queryForObject("select id from prj_pricing where project_id = ? "
                + "and supplier_id is null and stage = ? and deleted = false", Long.class, pid, s2);
        jdbc.update("insert into prj_pricing (project_id, supplier_id, combination_row_id, stage, "
                + "data_type, unit, ap_price, ranges) values (?, 999, ?, ?, '文本情感', '张', 1, '[]'::jsonb)",
                pid, comboId, s2);
        String upd = post("/api/project/update", updateFlat(code, "挂锁项目" + sfx,
                List.of(csA), List.of(row(csA, "语音转写", "条", null, 10, 100, 12, null,
                        List.of(price(s1, 6, 0))))));
        assertThat(read(upd, "$.code", String.class)).isEqualTo("PRJ-0044");
    }

    // ---------------------------------------------------------------- assertions

    private void assertMainAndRows(String json, String nameA, String csA, String csB,
            String s1, String s2, String s3) {
        assertThat(list(json, "$.data.stages")).containsExactly(s1, s2, s3);
        assertThat(list(json, "$.data.customerStageIds")).containsExactly(csA, csB);
        assertThat(list(json, "$.data.customerStageNames")).containsExactly(nameA, "平铺客户B" + sfx);
        assertThat(read(json, "$.data.customerStageId", String.class)).isEqualTo(csA);
        assertThat(read(json, "$.data.customerStageName", String.class)).isEqualTo(nameA);
        assertThat(read(json, "$.data.ar", String.class)).isEqualTo("10");
        assertThat(list(json, "$.data.pricingRows")).hasSize(2);
        assertThat(read(json, "$.data.lines[0].combos[0].queue", String.class)).isEqualTo("加急");
        assertRowA(json, csA, s1, s2);
        assertRowB(json, csB, s3);
    }

    private void assertRowA(String json, String csA, String s1, String s2) {
        assertThat(read(json, "$.data.pricingRows[0].customerStageId", String.class)).isEqualTo(csA);
        assertThat(read(json, "$.data.pricingRows[0].type", String.class)).isEqualTo("语音转写");
        assertThat(read(json, "$.data.pricingRows[0].unit", String.class)).isEqualTo("条");
        assertThat(read(json, "$.data.pricingRows[0].queue", String.class)).isEqualTo("加急");
        assertThat(read(json, "$.data.pricingRows[0].remark", String.class)).isEqualTo("备注一");
        assertThat(read(json, "$.data.pricingRows[0].ar", String.class)).isEqualTo("10");
        assertThat(num(json, "$.data.pricingRows[0].est")).isEqualTo(100.0);
        assertThat(num(json, "$.data.pricingRows[0].people")).isEqualTo(12.0);
        assertThat(list(json, "$.data.pricingRows[0].stages")).hasSize(2);
        assertThat(read(json, "$.data.pricingRows[0].stages[0].stage", String.class)).isEqualTo(s1);
        assertThat(read(json, "$.data.pricingRows[0].stages[0].ap", String.class)).isEqualTo("6");
        assertThat(num(json, "$.data.pricingRows[0].stages[0].done")).isEqualTo(30.0);
        assertThat(read(json, "$.data.pricingRows[0].stages[1].stage", String.class)).isEqualTo(s2);
        assertThat(read(json, "$.data.pricingRows[0].stages[1].ap", String.class)).isEqualTo("4");
        assertThat(num(json, "$.data.pricingRows[0].stages[1].done")).isEqualTo(20.0);
    }

    private void assertRowB(String json, String csB, String s3) {
        assertThat(read(json, "$.data.pricingRows[1].customerStageId", String.class)).isEqualTo(csB);
        assertThat(read(json, "$.data.pricingRows[1].stages[0].stage", String.class)).isEqualTo(s3);
        assertThat(read(json, "$.data.pricingRows[1].stages[0].ap", String.class)).isEqualTo("5");
    }

    private void assertSharedComboRows(long pid, String s1, String s2, String s3) {
        assertThat(comboRow(pid, s1)).containsEntry("queue", "加急").containsEntry("remark", "备注一");
        assertThat(comboRow(pid, s1).get("ar_price")).isNull();
        assertThat(bd(comboRow(pid, s1), "est_qty")).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(comboRow(pid, s1).get("supplier_headcount")).isEqualTo(0);
        Map<String, Object> cpA = customerRow(pid, "语音转写", "条");
        assertThat(bd(cpA, "ar_price")).isEqualByComparingTo("10");
        assertThat(bd(cpA, "est_qty")).isEqualByComparingTo("100");
        assertThat(cpA.get("supplier_headcount")).isEqualTo(12);
        assertThat(cpA.get("queue")).isEqualTo("加急");
        assertThat(comboRow(pid, s2)).containsEntry("queue", "加急").containsEntry("remark", "备注一");
        assertThat(comboRow(pid, s2).get("ar_price")).isNull();
        assertThat(comboRow(pid, s2).get("supplier_headcount")).isEqualTo(0);
        Map<String, Object> cpB = customerRow(pid, "文本情感", "张");
        assertThat(bd(cpB, "ar_price")).isEqualByComparingTo("8");
        assertThat(cpB.get("supplier_headcount")).isEqualTo(3);
        assertThat(cpB.get("queue")).isNull();
        assertThat(comboRow(pid, s3).get("queue")).isNull();
    }

    private void assertDefaultTemplateAttached(long pid) {
        String defaultTemplate = firstTemplateId();
        assertThat(jdbc.queryForObject("select count(*) from prj_pricing_line "
                + "where project_id = ? and deleted = false and template_id <> ?::bigint",
                Long.class, pid, defaultTemplate)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from prj_pricing_line "
                + "where project_id = ? and deleted = false", Long.class, pid)).isEqualTo(3L);
    }

    private void assertLegacyProjection(String json, String s1, String s3) {
        List<Map<String, Object>> legacy = list(json, "$.data.pricing");
        assertThat(legacy).hasSize(3);
        Map<String, Object> first = legacy.stream()
                .filter(r -> s1.equals(r.get("stage"))).findFirst().orElseThrow();
        assertThat(first.get("ar")).isEqualTo("10");
        assertThat(first.get("people")).isEqualTo(12);
        Map<String, Object> third = legacy.stream()
                .filter(r -> s3.equals(r.get("stage"))).findFirst().orElseThrow();
        assertThat(third.get("ar")).isEqualTo("8");
        assertThat(third.get("people")).isEqualTo(3);
    }

    // ---------------------------------------------------------------- helpers

    private String saveStage(String name, List<String> stages) {
        String json = post("/api/pricingConfig/customerStageSave",
                Map.of("name", name, "stages", stages, "sortNo", 1));
        assertThat(read(json, "$.code", String.class)).as(json).isEqualTo("OK");
        return jdbc.queryForObject("select id::text from prj_customer_stage "
                + "where name = ? and deleted = false", String.class, name);
    }

    private Map<String, Object> createBody(String name, List<String> customerStages,
            List<Map<String, Object>> rows) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("customer", pool);
        body.put("pms", List.of("沈枭雄"));
        body.put("bizOwners", List.of("林川"));
        body.put("started", "2026-09-01");
        body.put("customerStages", customerStages);
        body.put("pricingRows", rows);
        return body;
    }

    private String createFlat(String name, List<String> customerStages,
            List<Map<String, Object>> rows) {
        return post("/api/project/create", createBody(name, customerStages, rows));
    }

    private Map<String, Object> updateFlat(String code, String name, List<String> customerStages,
            List<Map<String, Object>> rows) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("name", name);
        body.put("pm", "沈枭雄");
        body.put("started", "2026-09-01");
        body.put("customer", pool);
        body.put("customerStages", customerStages);
        body.put("pricingRows", rows);
        body.put("reason", "计价测试调价");
        return body;
    }

    private static Map<String, Object> row(String customerStage, String type, String unit,
            String queue, Object ar, Object est, Integer people, String remark,
            List<Map<String, Object>> stagePrices) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("customerStage", customerStage);
        map.put("type", type);
        map.put("unit", unit);
        map.put("queue", queue);
        map.put("ar", ar);
        map.put("est", est);
        map.put("people", people);
        map.put("remark", remark);
        map.put("stagePrices", stagePrices);
        return map;
    }

    private static Map<String, Object> price(String stage, Object ap, Object doneManual) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("stage", stage);
        map.put("ap", ap);
        map.put("doneManual", doneManual);
        return map;
    }

    private static double num(String json, String path) {
        Number n = read(json, path, Number.class);
        return n.doubleValue();
    }

    private static BigDecimal bd(Map<String, Object> row, String key) {
        return new BigDecimal(String.valueOf(row.get(key)));
    }

    private Map<String, Object> customerRow(long projectId, String type, String unit) {
        return jdbc.queryForMap("select ar_price, est_qty, supplier_headcount, queue, remark "
                + "from prj_customer_pricing where project_id = ? and data_type = ? and unit = ? "
                + "and deleted = false", projectId, type, unit);
    }

    private Map<String, Object> comboRow(long projectId, String stage) {
        return jdbc.queryForMap("select stage, ar_price, est_qty, supplier_headcount, queue, remark "
                + "from prj_pricing where project_id = ? and supplier_id is null and stage = ? "
                + "and deleted = false", projectId, stage);
    }

    private long activeCount(String table, long projectId, String stage) {
        return jdbc.queryForObject("select count(*) from " + table
                + " where project_id = ? and stage = ? and deleted = false",
                Long.class, projectId, stage);
    }

    private String firstTemplateId() {
        return jdbc.queryForObject("select id::text from prj_combo_template "
                + "where name = '数据类型×单位' and deleted = false limit 1", String.class);
    }

    private long pidOf(String code) {
        return jdbc.queryForObject("select id from prj_project where code = ?", Long.class, code);
    }
    @SuppressWarnings("unchecked")
    private static <T> List<T> list(String json, String path) {
        return read(json, path, List.class);
    }
}
