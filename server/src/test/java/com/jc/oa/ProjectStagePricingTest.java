package com.jc.oa;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 环节计价配置大改 · 服务器侧表驱动验收 (V297, 依据 docs/任务计划-环节计价配置大改-2026-12-15.md §3.1):
 * 客户环节自动带出执行环节一级行 / 组合唯一闸 / 因子值域字典闸 / 结构锁 (有量禁删改) /
 * 客户环节引用锁 / ar 上移项目 / 供应商按组合行 id 挂 ap。
 */
public class ProjectStagePricingTest extends ProjectPersonnelFixture {

    private String pool;
    private final String sfx = Long.toString(System.nanoTime(), 36);

    @BeforeEach
    void seedStubs() {
        pool = String.valueOf(personnelCustomerPool("林川"));
        jdbc.update("delete from sys_dict_data where dict_type = 'acceptStage'");
    }

    @Test
    void customerStageAutoExpandsTierLinesAndArLandsOnProject() {
        String a = "标" + sfx;
        String b = "检" + sfx;
        String name = "标+检冒烟" + sfx;
        String stageId = saveStage(name, List.of(a, b));
        String json = post("/api/project/create", Map.of(
                "name", "三层冒烟项目", "customer", pool, "pms", List.of("沈枭雄"),
                "bizOwners", List.of("林川"), "started", "2026-09-01",
                "customerStage", stageId, "ar", 12.5,
                "lines", List.of(Map.of("stage", a))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(list(json, "$.data.lines")).hasSize(2);
        assertThat(read(json, "$.data.lines[0].stage", String.class)).isEqualTo(a);
        assertThat(read(json, "$.data.lines[1].stage", String.class)).isEqualTo(b);
        assertThat(read(json, "$.data.ar", String.class)).isEqualTo("12.5");
        assertThat(read(json, "$.data.customerStageName", String.class)).isEqualTo(name);
    }

    @Test
    void comboDuplicateAndDictDomainGates() {
        String a = "标注" + sfx;
        String b = "质检" + sfx;
        String stageId = saveStage("标注+质检冒烟" + sfx, List.of(a, b));
        String templateId = firstTemplateId();
        String code = createProjectWithLines(stageId, a, templateId, List.of(
                Map.of("vals", Map.of("data_type", "语音转写", "unit", "条"), "est", 5)));
        assertThat(code).isNotBlank();
        Map<String, Object> same = Map.of("vals", Map.of("data_type", "语音转写", "unit", "条"));
        String dup = post("/api/project/update", updateBody(code, stageId, a, templateId,
                List.of(same, same)));
        assertThat(read(dup, "$.code", String.class)).isEqualTo("PRJ-0043");
        String out = post("/api/project/update", updateBody(code, stageId, a, templateId,
                List.of(Map.of("vals", Map.of("data_type", "语音转写", "unit", "斤")))));
        assertThat(read(out, "$.code", String.class)).isEqualTo("PRJ-0051");
    }

    @Test
    void referencedComboIsStructurallyLocked() {
        String a = "锁定" + sfx;
        String stageId = saveStage("标注锁定冒烟" + sfx, List.of(a));
        String templateId = firstTemplateId();
        String code = createProjectWithLines(stageId, a, templateId, List.of(
                Map.of("vals", Map.of("data_type", "语音转写", "unit", "条"), "est", 5, "doneManual", 3)));
        String edit = post("/api/project/update", updateBody(code, stageId, a, templateId,
                List.of(Map.of("vals", Map.of("data_type", "文本情感", "unit", "条")))));
        assertThat(read(edit, "$.code", String.class)).isEqualTo("PRJ-0044");
        String del = post("/api/project/update", Map.of(
                "id", code, "name", "锁定冒烟项目", "pm", "沈枭雄", "started", "2026-09-01",
                "customerStage", stageId,
                "lines", List.of(Map.of("stage", a, "templateId", templateId, "combos", List.of()))));
        assertThat(read(del, "$.code", String.class)).isEqualTo("PRJ-0044");
    }

    /** V297 未回填的 legacy 空环节自身行不得拦新三层 update 的环节闸 (曾报 PRJ-0028「」) */
    @Test
    void updateWithLinesIgnoresLegacyBlankStageRows() {
        String a = "遗留" + sfx;
        String stageId = saveStage("遗留空环节冒烟" + sfx, List.of(a));
        String templateId = firstTemplateId();
        String code = createProjectWithLines(stageId, a, templateId, List.of());
        jdbc.update("insert into prj_pricing (project_id, data_type, unit, stage) values (?, ?, ?, ?)",
                pidOf(code), "语音转写", "条", "");
        String json = post("/api/project/update", Map.of(
                "id", code, "name", "遗留空环节冒烟项目", "pm", "沈枭雄", "started", "2026-09-01",
                "customerStage", stageId,
                "lines", List.of(Map.of("stage", a, "templateId", templateId, "combos", List.of()))));
        assertThat(read(json, "$.code", String.class)).as(json).isEqualTo("OK");
    }

    @Test
    void referencedCustomerStageCannotBeDeletedOrEdited() {
        String a = "引用" + sfx;
        String stageId = saveStage("引用锁冒烟" + sfx, List.of(a));
        String templateId = firstTemplateId();
        String code = createProjectWithLines(stageId, a, templateId, List.of());
        assertThat(code).isNotBlank();
        String del = post("/api/pricingConfig/customerStageDel", Map.of("id", stageId));
        assertThat(read(del, "$.code", String.class)).isEqualTo("PRJ-0042");
        String edit = post("/api/pricingConfig/customerStageSave", Map.of(
                "id", stageId, "name", "引用锁冒烟" + sfx, "stages", List.of(a, "补" + sfx)));
        assertThat(read(edit, "$.code", String.class)).isEqualTo("PRJ-0042");
    }

    @Test
    void supplierMountsComboById() {
        String a = "挂载" + sfx;
        String stageId = saveStage("挂载冒烟" + sfx, List.of(a));
        String templateId = firstTemplateId();
        String code = createProjectWithLines(stageId, a, templateId, List.of(
                Map.of("vals", Map.of("data_type", "语音转写", "unit", "条"), "est", 5)));
        long pid = pidOf(code);
        insertSupplier(1, "数点科技有限公司");
        String comboId = jdbc.queryForObject("select id::text from prj_pricing where project_id = ? "
                + "and supplier_id is null and deleted = false order by id limit 1", String.class, pid);
        String add = post("/api/project/party-add", Map.of("id", code, "sup", "S-0001",
                "items", List.of(Map.of("comboId", comboId, "type", "语音转写", "unit", "条",
                        "stage", a, "ap", 6))));
        assertThat(read(add, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(add, "$.data.parties[0].items[0].comboId", String.class)).isEqualTo(comboId);
        assertThat(read(add, "$.data.parties[0].items[0].ap", String.class)).isEqualTo("6");
    }

    /** 组合行执行价 ap: 创建落库/回读、改价、留空清为 null (价未定)、缺键保持原值 */
    @Test
    void comboApPersistsEditsAndClears() {
        String a = "执行价" + sfx;
        String stageId = saveStage("执行价冒烟" + sfx, List.of(a));
        String templateId = firstTemplateId();
        String code = createProjectWithLines(stageId, a, templateId, List.of(
                Map.of("vals", Map.of("data_type", "语音转写", "unit", "条"), "est", 5, "ap", 3.5)));
        long pid = pidOf(code);
        assertThat(jdbc.queryForObject("select ap_price from prj_pricing where project_id = ? "
                + "and supplier_id is null and deleted = false", BigDecimal.class, pid))
                .isEqualByComparingTo("3.5");
        String upd = post("/api/project/update", apBody(code, stageId, a, templateId, List.of(
                Map.of("vals", Map.of("data_type", "语音转写", "unit", "条"), "est", 5, "ap", 4))));
        assertThat(read(upd, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(upd, "$.data.lines[0].combos[0].ap", String.class)).isEqualTo("4");
        String cleared = post("/api/project/update", apBody(code, stageId, a, templateId, List.of(
                Map.of("vals", Map.of("data_type", "语音转写", "unit", "条"), "est", 5, "ap", ""))));
        assertThat(read(cleared, "$.code", String.class)).isEqualTo("OK");
        assertThat((Object) read(cleared, "$.data.lines[0].combos[0].ap", Object.class)).isNull();
        post("/api/project/update", apBody(code, stageId, a, templateId, List.of(
                Map.of("vals", Map.of("data_type", "语音转写", "unit", "条"), "est", 5, "ap", 6))));
        String kept = post("/api/project/update", apBody(code, stageId, a, templateId, List.of(
                Map.of("vals", Map.of("data_type", "语音转写", "unit", "条"), "est", 6))));
        assertThat(read(kept, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(kept, "$.data.lines[0].combos[0].ap", String.class)).isEqualTo("6");
        jdbc.update("delete from prj_pricing where project_id = ?", pid);
        jdbc.update("delete from prj_project where id = ?", pid);
    }

    // ---------------------------------------------------------------- helpers

    @SuppressWarnings("unchecked")
    private static <T> List<T> list(String json, String path) {
        return read(json, path, List.class);
    }

    private String saveStage(String name, List<String> stages) {
        String json = post("/api/pricingConfig/customerStageSave",
                Map.of("name", name, "stages", stages, "sortNo", 99));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        return jdbc.queryForObject("select id::text from prj_customer_stage "
                + "where name = ? and deleted = false", String.class, name);
    }

    private String firstTemplateId() {
        return jdbc.queryForObject("select id::text from prj_combo_template "
                + "where name = '数据类型×单位' and deleted = false limit 1", String.class);
    }

    private String createProjectWithLines(String stageId, String stage, String templateId,
            List<Map<String, Object>> combos) {
        String json = post("/api/project/create", Map.of(
                "name", "三层冒烟项目-" + System.nanoTime(), "customer", pool, "pms", List.of("沈枭雄"),
                "bizOwners", List.of("林川"), "started", "2026-09-01",
                "customerStage", stageId,
                "lines", List.of(Map.of("stage", stage, "templateId", templateId, "combos", combos))));
        assertThat(json).contains("\"code\":\"OK\"");
        return read(json, "$.data.id", String.class);
    }

    private Map<String, Object> updateBody(String code, String stageId, String stage, String templateId,
            List<Map<String, Object>> combos) {
        return body(code, "锁定冒烟项目", stageId, stage, templateId, combos);
    }

    private Map<String, Object> apBody(String code, String stageId, String stage, String templateId,
            List<Map<String, Object>> combos) {
        return body(code, "执行价冒烟项目", stageId, stage, templateId, combos);
    }

    private static Map<String, Object> body(String code, String name, String stageId, String stage,
            String templateId, List<Map<String, Object>> combos) {
        return Map.of("id", code, "name", name, "pm", "沈枭雄", "started", "2026-09-01",
                "customerStage", stageId, "reason", "计价测试调价",
                "lines", List.of(Map.of("stage", stage, "templateId", templateId, "combos", combos)));
    }

    private long pidOf(String code) {
        return jdbc.queryForObject("select id from prj_project where code = ?", Long.class, code);
    }
}
