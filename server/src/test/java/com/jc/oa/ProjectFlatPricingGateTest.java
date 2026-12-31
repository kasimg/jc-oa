package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 计价配置回旧版 · 平铺写链门禁与配置面锁验收 (V306, 依据 docs/任务计划-计价配置回旧版-2026-12-16.md §3.1):
 * 客户环节必选/不存在/项目内重叠、行客户环节越界、同块重复、字典值域、队列/备注上限、
 * 客户环节字典允许交叉执行环节但同项目禁重、自定义模板拒 PRJ-0062、种子因子/默认模板锁 PRJ-0064。
 */
public class ProjectFlatPricingGateTest extends ProjectPersonnelFixture {

    private String pool;
    private final String sfx = Long.toString(System.nanoTime(), 36);

    @BeforeEach
    void seedStubs() {
        pool = String.valueOf(personnelCustomerPool("林川"));
        jdbc.update("delete from sys_dict_data where dict_type = 'acceptStage'");
    }

    @Test
    void flatCustomerStageAndRowOwnerGates() {
        String s1 = "校验" + sfx;
        String s2 = "校验二" + sfx;
        String csA = saveStage("校验客户A" + sfx, List.of(s1));
        String csB = saveStage("校验客户B" + sfx, List.of(s2));
        assertThat(codeOf("空客户环节项目" + sfx, List.of(), List.of())).isEqualTo("PRJ-0040");
        assertThat(codeOf("不存在客户环节" + sfx, List.of("999999999"), List.of()))
                .isEqualTo("PRJ-0041");
        assertThat(codeOf("越界行项目" + sfx, List.of(csA), List.of(
                row(csB, "语音转写", "条", null, List.of(price(s2, 6, 0))))))
                .isEqualTo("PRJ-0065");
        assertThat(codeOf("同块重复项目" + sfx, List.of(csA), List.of(
                row(csA, "语音转写", "条", null, List.of(price(s1, 6, 0))),
                row(csA, "语音转写", "条", null, List.of(price(s1, 5, 0))))))
                .isEqualTo("PRJ-0043");
        assertThat(codeOf("字典越域项目" + sfx, List.of(csA), List.of(
                row(csA, "未知类型", "条", null, List.of(price(s1, 6, 0))))))
                .isEqualTo("PRJ-0030");
    }

    @Test
    void flatDedupeIncludesQueueAndRemark() {
        String s1 = "维度" + sfx;
        String csA = saveStage("维度客户" + sfx, List.of(s1));
        assertThat(codeOf("同维度重复项目" + sfx, List.of(csA), List.of(
                row(csA, "语音转写", "条", "甲", null, 100, 12, "单镜头", List.of(price(s1, 20, 0))),
                row(csA, "语音转写", "条", "甲", null, 100, 12, " 单镜头 ", List.of(price(s1, 21, 0))))))
                .isEqualTo("PRJ-0043");
        assertThat(codeOf("同维度异队列项目" + sfx, List.of(csA), List.of(
                row(csA, "语音转写", "条", "乙", null, 100, 12, "单镜头", List.of(price(s1, 22, 0))),
                row(csA, "语音转写", "条", "甲", null, 100, 12, "单镜头", List.of(price(s1, 23, 0))))))
                .isEqualTo("OK");
        String twoRemarks = createFlat("同类型异备注项目" + sfx, List.of(csA), List.of(
                row(csA, "语音转写", "条", "甲", null, 100, 12, "单镜头", List.of(price(s1, 20, 0))),
                row(csA, "语音转写", "条", "甲", null, 100, 12, "多镜头", List.of(price(s1, 24, 0)))));
        assertThat(read(twoRemarks, "$.code", String.class)).isEqualTo("OK");
        assertThat(list(twoRemarks, "$.data.pricingRows")).hasSize(2);
        assertThat(list(twoRemarks, "$.data.pricingRows[0].stages[0].details")).hasSize(1);
        assertThat(list(twoRemarks, "$.data.pricingRows[1].stages[0].details")).hasSize(1);
    }

    @Test
    void flatQueueAndRemarkLengthGates() {
        String s1 = "长度" + sfx;
        String csA = saveStage("长度客户A" + sfx, List.of(s1));
        String longQueue = createFlat("队列超长项目" + sfx, List.of(csA), List.of(
                row(csA, "语音转写", "条", "长".repeat(101), null, 100, 12, null,
                        List.of(price(s1, 6, 0)))));
        assertThat(read(longQueue, "$.message", String.class)).contains("队列过长");
        String longRemark = createFlat("备注超长项目" + sfx, List.of(csA), List.of(
                row(csA, "语音转写", "条", null, null, 100, 12, "备".repeat(501),
                        List.of(price(s1, 6, 0)))));
        assertThat(read(longRemark, "$.message", String.class)).contains("备注过长");
    }

    @Test
    void customerStageMayOverlapAndProjectCanSelectBoth() {
        String s1 = "查重" + sfx;
        String csA = saveStage("查重客户A" + sfx, List.of(s1));
        String dupDict = post("/api/pricingConfig/customerStageSave", Map.of(
                "name", "字典重叠客户环节" + sfx, "stages", List.of(s1)));
        assertThat(read(dupDict, "$.code", String.class)).as(dupDict).isEqualTo("OK");
        String overlapId = jdbc.queryForObject("select id::text from prj_customer_stage "
                + "where name = ? and deleted = false", String.class, "字典重叠客户环节" + sfx);
        String overlap = createFlat("环节重叠项目" + sfx, List.of(csA, overlapId), List.of());
        assertThat(read(overlap, "$.code", String.class)).as(overlap).isEqualTo("OK");
        assertThat(list(overlap, "$.data.customerStageIds")).containsExactly(csA, overlapId);
        assertThat(list(overlap, "$.data.stages")).isEmpty();
    }

    @Test
    void flatWriteRejectsCustomTemplateProject() {
        String s1 = "自定义" + sfx;
        String cs = saveStage("自定义客户环节" + sfx, List.of(s1));
        String fcode = "f" + sfx;
        assertThat(read(post("/api/pricingConfig/factorSave", Map.of(
                "code", fcode, "label", "难度" + sfx, "dictType", "dataType")),
                "$.code", String.class)).isEqualTo("OK");
        String tname = "数据类型×难度" + sfx;
        assertThat(read(post("/api/pricingConfig/templateSave", Map.of(
                "name", tname, "factorCodes", List.of("data_type", fcode))),
                "$.code", String.class)).isEqualTo("OK");
        String code = createCustomTemplateProject(s1, cs, fcode, tname);
        String flat = post("/api/project/update", updateFlat(code, "自定义模板项目" + sfx,
                List.of(cs), List.of(row(cs, "语音转写", "条", null, null, 100, 12, null,
                        List.of(price(s1, 6, 0))))));
        assertThat(read(flat, "$.code", String.class)).isEqualTo("PRJ-0062");
        assertThat(read(flat, "$.message", String.class))
                .isEqualTo("该项目使用了自定义计价维度，旧表单暂不支持编辑");
    }

    @Test
    void seedFactorAndDefaultTemplateAreLocked() {
        String config = get("/api/pricingConfig");
        assertThat(read(config, "$.code", String.class)).isEqualTo("OK");
        List<Map<String, Object>> factors = list(config, "$.data.rows.factors");
        Map<String, Object> seedFactor = factors.stream()
                .filter(f -> "data_type".equals(f.get("code"))).findFirst().orElseThrow();
        assertThat(seedFactor.get("locked")).isEqualTo(Boolean.TRUE);
        List<Map<String, Object>> templates = list(config, "$.data.rows.templates");
        Map<String, Object> defaultT = templates.stream()
                .filter(t -> "数据类型×单位".equals(t.get("name"))).findFirst().orElseThrow();
        assertThat(defaultT.get("locked")).isEqualTo(Boolean.TRUE);
        String factorId = jdbc.queryForObject("select id::text from prj_factor "
                + "where code = 'data_type' and deleted = false", String.class);
        String templateId = firstTemplateId();
        assertSeedLocked(factorId, templateId);
    }

    // ---------------------------------------------------------------- helpers

    private void assertSeedLocked(String factorId, String templateId) {
        String[] responses = {
            post("/api/pricingConfig/factorSave", Map.of("id", factorId,
                    "code", "data_type", "label", "改名", "dictType", "dataType")),
            post("/api/pricingConfig/factorDel", Map.of("id", factorId)),
            post("/api/pricingConfig/templateSave", Map.of("id", templateId,
                    "name", "数据类型×单位", "factorCodes", List.of("data_type", "unit"))),
            post("/api/pricingConfig/templateDel", Map.of("id", templateId))
        };
        for (String json : responses) {
            assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0064");
            assertThat(read(json, "$.message", String.class))
                    .isEqualTo("内置因子和默认模板不能删除或修改");
        }
    }

    private String createCustomTemplateProject(String stage, String cs, String fcode, String tname) {
        String templateId = jdbc.queryForObject("select id::text from prj_combo_template "
                + "where name = ? and deleted = false", String.class, tname);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "自定义模板项目" + sfx);
        body.put("customer", pool);
        body.put("pms", List.of("沈枭雄"));
        body.put("bizOwners", List.of("林川"));
        body.put("started", "2026-09-01");
        body.put("customerStage", cs);
        body.put("lines", List.of(Map.of("stage", stage, "templateId", templateId,
                "combos", List.of(Map.of("vals", Map.of("data_type", "语音转写", fcode, "语音转写"),
                        "est", 1)))));
        String created = post("/api/project/create", body);
        assertThat(read(created, "$.code", String.class)).isEqualTo("OK");
        return read(created, "$.data.id", String.class);
    }

    private String saveStage(String name, List<String> stages) {
        String json = post("/api/pricingConfig/customerStageSave",
                Map.of("name", name, "stages", stages, "sortNo", 1));
        assertThat(read(json, "$.code", String.class)).as(json).isEqualTo("OK");
        return jdbc.queryForObject("select id::text from prj_customer_stage "
                + "where name = ? and deleted = false", String.class, name);
    }

    private String codeOf(String name, List<String> customerStages,
            List<Map<String, Object>> rows) {
        return read(createFlat(name, customerStages, rows), "$.code", String.class);
    }

    private String createFlat(String name, List<String> customerStages,
            List<Map<String, Object>> rows) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("customer", pool);
        body.put("pms", List.of("沈枭雄"));
        body.put("bizOwners", List.of("林川"));
        body.put("started", "2026-09-01");
        body.put("customerStages", customerStages);
        body.put("pricingRows", rows);
        return post("/api/project/create", body);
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

    private static Map<String, Object> row(String customerStage, String type, String unit,
            String queue, List<Map<String, Object>> stagePrices) {
        return row(customerStage, type, unit, queue, null, 100, 12, null, stagePrices);
    }

    private static Map<String, Object> price(String stage, Object ap, Object doneManual) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("stage", stage);
        map.put("ap", ap);
        map.put("doneManual", doneManual);
        return map;
    }

    private String firstTemplateId() {
        return jdbc.queryForObject("select id::text from prj_combo_template "
                + "where name = '数据类型×单位' and deleted = false limit 1", String.class);
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> list(String json, String path) {
        return read(json, path, List.class);
    }
}
