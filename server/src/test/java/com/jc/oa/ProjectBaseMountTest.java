package com.jc.oa;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 03: 执行计价明细挂载基地、独立参考价与调价记录、引用保护锁与改单位清空留痕集成测试。
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
public class ProjectBaseMountTest extends ProjectPersonnelFixture {

    private String pool;
    private final String sfx = Long.toString(System.nanoTime(), 36);

    @BeforeEach
    void seedStubs() {
        pool = String.valueOf(personnelCustomerPool("林川"));
        jdbc.update("delete from sys_dict_data where dict_type = 'acceptStage'");
    }

    @Test
    void mountMultipleBasesAlongsideSuppliersWithIndependentPricesAndHistory() {
        String stage = "基标" + sfx;
        String cs = saveStage("基客" + sfx, List.of(stage));
        String created = createFlat("基地挂载项目" + sfx, List.of(cs), List.of(
                row(cs, "语音转写", "条", null, 10, 100, 2, null, List.of(detail(stage, "语音转写", "条", 5, 0)))));
        String code = read(created, "$.data.id", String.class);
        long pid = pidOf(code);
        String detailId = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        long baseA = insertBase("基地A" + sfx, "BA-" + sfx, 1, true);
        long baseB = insertBase("基地B" + sfx, "BB-" + sfx, 1, true);
        long disabledBase = insertBase("未开启基地" + sfx, "BC-" + sfx, 1, false);
        mountConcurrentSupplier(code, detailId, stage);
        assertInvalidBaseMounts(code, detailId, baseA, disabledBase);
        assertFirstAndPriceChangeHistory(code, pid, detailId, baseA, baseB);
        assertPricingConfigHistoryAndUnmount(code, detailId, baseA, baseB, disabledBase);
    }

    private void mountConcurrentSupplier(String code, String detailId, String stage) {
        insertSupplier(8901, "并发商" + sfx);
        assertThat(read(post("/api/project/party-add", Map.of("id", code, "sup", "S-8901",
                "items", List.of(Map.of("comboId", detailId, "type", "语音转写", "unit", "条", "stage", stage, "ap", 3)))),
                "$.code", String.class)).isEqualTo("OK");
    }

    private void assertInvalidBaseMounts(String code, String detailId, long baseA, long disabledBase) {
        assertThat(read(saveBases(code, detailId, List.of(baseItem(disabledBase, "2.5")), null), "$.code", String.class))
                .isEqualTo("PRJ-0082");
        assertThat(read(saveBases(code, detailId, List.of(baseItem(baseA, "2.5"), baseItem(baseA, "3.0")), null),
                "$.code", String.class)).isEqualTo("PRJ-0083");
        assertThat(read(saveBases(code, detailId, List.of(baseItem(baseA, "-1")), null), "$.code", String.class))
                .isEqualTo("PRJ-0084");
    }

    private void assertFirstAndPriceChangeHistory(String code, long pid, String detailId, long baseA, long baseB) {
        String first = saveBases(code, detailId, List.of(baseItem(baseA, "2.3456"), baseItem(baseB, null)), null);
        assertThat(read(first, "$.code", String.class)).as(first).isEqualTo("OK");
        assertThat(list(first, "$.data.pricingRows[0].stages[0].details[0].mountedBases"))
                .containsExactly("基地A" + sfx, "基地B" + sfx);
        assertThat(list(first, "$.data.pricingRows[0].stages[0].details[0].pricedBases"))
                .containsExactly("基地A" + sfx);
        assertThat(read(first, "$.data.pricingRows[0].stages[0].details[0].keyLocked", Boolean.class)).isFalse();
        assertThat(read(first, "$.data.pricingRows[0].stages[0].details[0].deleteLocked", Boolean.class)).isTrue();
        assertThat(read(first, "$.data.pricingRows[0].stages[0].details[0].baseMounts[0].ap", String.class))
                .isEqualTo("2.3456");
        assertThat(read(saveBases(code, detailId, List.of(baseItem(baseA, "2.3456"), baseItem(baseB, "1.8")), null),
                "$.code", String.class)).isEqualTo("OK");
        assertThat(read(saveBases(code, detailId, List.of(baseItem(baseA, "2.9"), baseItem(baseB, "1.8")), null),
                "$.code", String.class)).isEqualTo("PRJ-0078");
        String changed = saveBases(code, detailId, List.of(baseItem(baseA, "2.9"), baseItem(baseB, "1.8")), "基地工价调整");
        assertThat(read(changed, "$.code", String.class)).as(changed).isEqualTo("OK");
        Map<String, Object> auditRow = jdbc.queryForMap(
                "select created_at, updated_at, updated_by from prj_pricing_base "
                        + "where project_id = ? and base_id = ? and deleted = false",
                pid, baseA);
        assertThat(auditRow.get("updated_at")).isNotNull();
        assertThat(auditRow.get("updated_by")).isNotNull();
        assertBasePriceChangeHistoryRow(pid, baseA, "基地A" + sfx);
    }

    private void assertBasePriceChangeHistoryRow(long pid, long baseA, String baseName) {
        List<Map<String, Object>> ph = jdbc.queryForList(
                "select side, entry_kind, base_id, base_name, price_field, price_before, price_after, "
                        + "operator_name, change_reason, effective_at "
                        + "from pricing_history where project_id = ? and base_id = ? and deleted = false order by id",
                pid, baseA);
        assertThat(ph).anySatisfy(r -> {
            assertThat(r.get("entry_kind")).isEqualTo("price_change");
            assertThat(r.get("side")).isEqualTo("execution");
            assertThat(r.get("base_name")).isEqualTo(baseName);
            assertThat(r.get("price_field")).isEqualTo("exec_ref_price");
            assertThat((BigDecimal) r.get("price_before")).isEqualByComparingTo("2.3456");
            assertThat((BigDecimal) r.get("price_after")).isEqualByComparingTo("2.9");
            assertThat(r.get("change_reason")).isEqualTo("基地工价调整");
            assertThat(String.valueOf(r.get("operator_name"))).isNotBlank();
            assertThat(r.get("effective_at")).isNotNull();
        });
    }

    private void assertPricingConfigHistoryAndUnmount(String code, String detailId, long baseA, long baseB,
            long disabledBase) {
        String configJson = get("/api/pricingConfig");
        assertThat(list(configJson, "$.data.rows.operatingBases"))
                .extracting(m -> String.valueOf(((Map<String, Object>) m).get("id")))
                .contains(String.valueOf(baseA), String.valueOf(baseB))
                .doesNotContain(String.valueOf(disabledBase));
        String histJson = get("/api/pricingHistory?project=" + code + "&executionDetailId=" + detailId);
        assertThat(list(histJson, "$.data.rows")).anySatisfy(r -> {
            Map<String, Object> row = (Map<String, Object>) r;
            assertThat(row.get("baseName")).isEqualTo("基地A" + sfx);
            assertThat(row.get("priceAfter")).isEqualTo("2.9");
        });
        assertThat(read(saveBases(code, detailId, List.of(baseItem(baseB, "1.8")), null), "$.code", String.class))
                .isEqualTo("PRJ-0078");
        assertThat(read(saveBases(code, detailId, List.of(baseItem(baseB, "1.8")), "取消基地A挂载"),
                "$.code", String.class)).isEqualTo("OK");
    }

    @Test
    void baseMountLockingTypeEditUnitResetAndBusinessLock() {
        String stage = "基锁" + sfx;
        String cs = saveStage("基锁客" + sfx, List.of(stage));
        String created = createFlat("基地锁项目" + sfx, List.of(cs), List.of(
                row(cs, "语音转写", "条", null, 10, 100, 2, null, List.of(detail(stage, "语音转写", "条", 5, 0)))));
        String code = read(created, "$.data.id", String.class);
        long pid = pidOf(code);
        String cpId = read(created, "$.data.pricingRows[0].id", String.class);
        String detailId = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        long baseA = insertBase("锁基地A" + sfx, "BLA-" + sfx, 1, true);
        assertThat(read(saveBases(code, detailId, List.of(baseItem(baseA, "3.25")), null), "$.code", String.class))
                .isEqualTo("OK");
        assertMountBlocksDeleteAllowsTypeEdit(code, cpId, detailId, cs, stage, baseA);
        assertUnitEditConfirmsClearsAndLogs(code, pid, cpId, detailId, cs, stage, baseA);
        assertUnmountReleasesAndTaskLocks(code, pid, cpId, detailId, cs, stage, baseA);
    }

    private void assertMountBlocksDeleteAllowsTypeEdit(String code, String cpId, String detailId, String cs,
            String stage, long baseA) {
        String delBlocked = post("/api/project/update", updateFlat(code, "基地锁项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "语音转写", "条", null, 10, 100, 2, null,
                        List.of(detail(stage, "文本情感", "条", 5, 0)))), false));
        assertThat(read(delBlocked, "$.code", String.class)).isEqualTo("PRJ-0044");
        assertThat(read(delBlocked, "$.message", String.class)).contains("锁基地A" + sfx);
        String typeEdited = post("/api/project/update", updateFlat(code, "基地锁项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "语音转写", "条", null, 10, 100, 2, null,
                        List.of(detailWithId(detailId, stage, "文本情感", "条", 5, 0)))), false));
        assertThat(read(typeEdited, "$.code", String.class)).as(typeEdited).isEqualTo("OK");
        assertThat(read(typeEdited, "$.data.pricingRows[0].stages[0].details[0].baseMounts[0].ap", String.class))
                .isEqualTo("3.25");
    }

    private void assertUnitEditConfirmsClearsAndLogs(String code, long pid, String cpId, String detailId,
            String cs, String stage, long baseA) {
        String needConfirm = post("/api/project/update", updateFlat(code, "基地锁项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "语音转写", "条", null, 10, 100, 2, null,
                        List.of(detailWithId(detailId, stage, "文本情感", "张", 5, 0)))), false));
        assertThat(read(needConfirm, "$.code", String.class)).isEqualTo("PRJ-0076");
        assertThat(read(needConfirm, "$.message", String.class)).contains("锁基地A" + sfx);
        String unitConfirmed = post("/api/project/update", updateFlat(code, "基地锁项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "语音转写", "条", null, 10, 100, 2, null,
                        List.of(detailWithId(detailId, stage, "文本情感", "张", 5, 0)))), true));
        assertThat(read(unitConfirmed, "$.code", String.class)).as(unitConfirmed).isEqualTo("OK");
        assertThat(read(unitConfirmed, "$.data.pricingRows[0].stages[0].details[0].baseMounts[0].ap", Object.class))
                .isNull();
        assertThat(jdbc.queryForObject(
                "select ap_price from prj_pricing_base where project_id = ? and base_id = ? and deleted = false",
                BigDecimal.class, pid, baseA)).isNull();
        assertThat(jdbc.queryForObject(
                "select count(*) from pricing_history where project_id = ? and base_id = ? and entry_kind = 'price_change' and price_after is null",
                Long.class, pid, baseA)).isGreaterThan(0L);
    }

    private void assertUnmountReleasesAndTaskLocks(String code, long pid, String cpId, String detailId,
            String cs, String stage, long baseA) {
        String unmounted = saveBases(code, detailId, List.of(), null);
        assertThat(read(unmounted, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(unmounted, "$.data.pricingRows[0].stages[0].details[0].deleteLocked", Boolean.class))
                .isFalse();
        jdbc.update("insert into base_task (project_id, base_id, title, status, stage, data_type, unit, deleted) "
                + "values (?, ?, '基地任务', 1, ?, '文本情感', '张', false)", pid, baseA, stage);
        String taskLocked = post("/api/project/update", updateFlat(code, "基地锁项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "语音转写", "条", null, 10, 100, 2, null,
                        List.of(detailWithId(detailId, stage, "文本情感", "条", 5, 0)))), false));
        assertThat(read(taskLocked, "$.code", String.class)).isEqualTo("PRJ-0044");
        assertThat(read(taskLocked, "$.message", String.class)).contains("基地任务");
    }

    private String saveBases(String code, String detailId, List<Map<String, Object>> items, String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("detailId", detailId);
        body.put("items", items);
        if (reason != null) {
            body.put("reason", reason);
        }
        return post("/api/project/detail-bases-save", body);
    }

    private static Map<String, Object> baseItem(long baseId, String ap) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("baseId", String.valueOf(baseId));
        m.put("ap", ap);
        return m;
    }

    private long insertBase(String name, String code, int status, boolean operatingEnabled) {
        Long deptId = jdbc.queryForObject(
                "select greatest(coalesce(max(dept_id), 900000), 900000) + 1 from base_info", Long.class);
        jdbc.update("insert into base_info (dept_id, code, name, status, operating_enabled, deleted) "
                + "values (?, ?, ?, ?, ?, false)", deptId, code, name, status, operatingEnabled);
        return jdbc.queryForObject("select id from base_info where code = ? and deleted = false", Long.class, code);
    }

    private String saveStage(String name, List<String> stages) {
        String json = post("/api/pricingConfig/customerStageSave", Map.of("name", name, "stages", stages, "sortNo", 1));
        assertThat(read(json, "$.code", String.class)).as(json).isEqualTo("OK");
        return jdbc.queryForObject("select id::text from prj_customer_stage where name = ? and deleted = false",
                String.class, name);
    }

    private String createFlat(String name, List<String> customerStages, List<Map<String, Object>> rows) {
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

    private Map<String, Object> updateFlat(String code, String name, List<String> cs,
            List<Map<String, Object>> rows, boolean confirmReset) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("name", name);
        body.put("pm", "沈枭雄");
        body.put("started", "2026-09-01");
        body.put("customer", pool);
        body.put("customerStages", cs);
        body.put("pricingRows", rows);
        body.put("confirmUnitPriceReset", confirmReset);
        body.put("reason", "计价测试调价");
        return body;
    }

    private static Map<String, Object> row(String cs, String type, String unit, String queue,
            Object ar, Object est, Integer people, String remark, List<Map<String, Object>> details) {
        return rowWithId(null, cs, type, unit, queue, ar, est, people, remark, details);
    }

    private static Map<String, Object> rowWithId(String id, String cs, String type, String unit,
            String queue, Object ar, Object est, Integer people, String remark, List<Map<String, Object>> details) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (id != null) { map.put("id", id); }
        map.put("customerStage", cs); map.put("type", type); map.put("unit", unit);
        map.put("queue", queue); map.put("ar", ar); map.put("est", est);
        map.put("people", people); map.put("remark", remark);
        String st = String.valueOf(details.get(0).get("_stage"));
        map.put("stages", List.of(Map.of("stage", st, "details", details.stream().map(d -> {
            Map<String, Object> c = new LinkedHashMap<>(d); c.remove("_stage"); return c; }).toList())));
        return map;
    }

    private static Map<String, Object> detail(String stage, String type, String unit, Object ap, Object doneManual) {
        return detailWithId(null, stage, type, unit, ap, doneManual);
    }

    private static Map<String, Object> detailWithId(String id, String stage, String type, String unit,
            Object ap, Object dm) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (id != null) { map.put("id", id); }
        map.put("_stage", stage); map.put("type", type); map.put("unit", unit);
        map.put("ap", ap); map.put("doneManual", dm);
        return map;
    }

    private long pidOf(String code) {
        return jdbc.queryForObject("select id from prj_project where code = ?", Long.class, code);
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> list(String json, String path) {
        return read(json, path, List.class);
    }
}
