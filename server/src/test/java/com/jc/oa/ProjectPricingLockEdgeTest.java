package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ADR 0011 计价配置锁定边界补测: 截图场景(零量仅挂载)、软删引用不锁、完成量/客户结算解耦、旧文案消失。
 */
public class ProjectPricingLockEdgeTest extends ProjectPersonnelFixture {

    private static final String OLD_MSG = "该组合行已产生完成量或已结算，不能删除或修改因子值";
    private String pool;
    private final String sfx = Long.toString(System.nanoTime(), 36);

    @BeforeEach
    void seedEdgeStubs() {
        pool = String.valueOf(personnelCustomerPool("林川"));
        jdbc.update("delete from sys_dict_data where dict_type = 'acceptStage'");
        jdbc.update("""
                insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort, status)
                values ('dataType', '默认', '默认', 9, 0),
                       ('unit', '人月', '人月', 9, 0),
                       ('unit', '人天', '人天', 10, 0)
                """);
    }

    @Test
    void screenshotZeroDoneMountedDetailAllowsRowAndDetailKeyEdits() {
        String stage = "标注" + sfx;
        String cs = saveStage("截图标" + sfx, List.of(stage));
        String name = "截图标项目" + sfx;
        String created = createFlat(name, List.of(cs), List.of(
                row(cs, "默认", "人月", null, null, 0, 0, "0713+0731专业组长",
                        List.of(detail(stage, "默认", "人天", null, 0)))));
        String code = read(created, "$.data.id", String.class);
        String cpId = read(created, "$.data.pricingRows[0].id", String.class);
        String detailId = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        String mounted = mountSupplier(code, detailId, stage);
        assertThat(read(mounted, "$.data.pricingRows[0].keyLocked", Boolean.class)).isFalse();
        assertThat(read(mounted, "$.data.pricingRows[0].deleteLocked", Boolean.class)).isTrue();
        assertThat(read(mounted, "$.data.pricingRows[0].stages[0].details[0].keyLocked", Boolean.class)).isFalse();
        assertThat(read(mounted, "$.data.pricingRows[0].stages[0].details[0].deleteLocked", Boolean.class)).isTrue();
        assertThat(list(mounted, "$.data.pricingRows[0].stages[0].details[0].pricedSuppliers")).isEmpty();

        // 客户计价行改关键字段: 与已挂载执行明细解耦, 不触发确认也不误报旧文案
        String remark = "0713+0731专业组长";
        String rowEdit = updateOne(code, name, cs, cpId, stage, detailId,
                "文本情感", "条", remark, "默认", "人天", 0);
        assertOk(rowEdit);
        assertThat(read(rowEdit, "$.data.pricingRows[0].type", String.class)).isEqualTo("文本情感");
        assertThat(read(rowEdit, "$.data.pricingRows[0].unit", String.class)).isEqualTo("条");
        assertThat(read(rowEdit, "$.data.pricingRows[0].stages[0].details[0].type", String.class)).isEqualTo("默认");
        assertThat(read(rowEdit, "$.data.pricingRows[0].stages[0].details[0].unit", String.class)).isEqualTo("人天");

        // 执行明细改类型+单位: 零量未生业务仅挂载, 未配价也须确认单位变更 (PRJ-0076), 确认后挂载行同步
        String detailEdit = updateOne(code, name, cs, cpId, stage, detailId,
                "文本情感", "条", remark, "文本情感", "张", 0);
        assertThat(read(detailEdit, "$.code", String.class)).isEqualTo("PRJ-0076");
        String detailEditOk = updateOne(code, name, cs, cpId, stage, detailId,
                "文本情感", "条", remark, "文本情感", "张", 0, true);
        assertOk(detailEditOk);
        assertThat(read(detailEditOk, "$.data.parties[0].items[0].type", String.class)).isEqualTo("文本情感");
        assertThat(read(detailEditOk, "$.data.parties[0].items[0].unit", String.class)).isEqualTo("张");
        assertThat(read(detailEditOk, "$.data.parties[0].items[0].ap", Object.class)).isNull();
        assertThat(jdbc.queryForObject("select count(*) from prj_change_log where project_id = ? and detail like '%张%'",
                Long.class, pidOf(code))).isGreaterThan(0L);
    }

    private String mountSupplier(String code, String detailId, String stage) {
        insertSupplier(9301, "截图商" + sfx);
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("comboId", detailId);
        item.put("type", "默认");
        item.put("unit", "人天");
        item.put("stage", stage);
        String mounted = post("/api/project/party-add", Map.of("id", code, "sup", "S-9301",
                "items", List.of(item)));
        assertThat(read(mounted, "$.code", String.class)).as(mounted).isEqualTo("OK");
        return mounted;
    }

    @Test
    void doneQtyEditableAndDeletedSettleRefsDoNotLock() {
        String stage = "锁边" + sfx;
        String cs = saveStage("锁边客户" + sfx, List.of(stage));
        String name = "锁边项目" + sfx;
        String created = createFlat(name, List.of(cs), List.of(
                row(cs, "语音转写", "条", null, null, 0, 0, null,
                        List.of(detail(stage, "语音转写", "条", null, 0)))));
        String code = read(created, "$.data.id", String.class);
        long pid = pidOf(code);
        String cpId = read(created, "$.data.pricingRows[0].id", String.class);
        String detailId = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        long openApply = insertSettleApply(pid, 9302, "锁边商" + sfx, "SA-EDGE-OPEN" + sfx, 1, false);
        insertSettleLine(openApply, Long.parseLong(detailId), true);
        long deadApply = insertSettleApply(pid, 9302, "锁边商" + sfx, "SA-EDGE-DEAD" + sfx, 5, true);
        insertSettleLine(deadApply, Long.parseLong(detailId), false);

        // 已删行/已删申请不锁执行明细
        assertOk(updateOne(code, name, cs, cpId, stage, detailId, "语音转写", "条", null, "文本情感", "张", 0));

        // 手填完成量始终可改；有量后改关键字段按真实原因拦，不带旧文案
        assertOk(updateOne(code, name, cs, cpId, stage, detailId, "语音转写", "条", null, "文本情感", "张", 1));
        assertBlocked(updateOne(code, name, cs, cpId, stage, detailId, "语音转写", "条", null, "文本情感", "条", 1),
                "已有完成量");
        assertOk(updateOne(code, name, cs, cpId, stage, detailId, "语音转写", "条", null, "文本情感", "张", 0));

        // 链上申请才锁；软删申请/明细后恢复可改
        jdbc.update("update settle_apply_line set deleted = false where apply_id = ?", openApply);
        assertBlocked(updateOne(code, name, cs, cpId, stage, detailId, "语音转写", "条", null, "文本情感", "条", 0),
                "存在审批中或已结算的结算申请");
        jdbc.update("update settle_apply set deleted = true where id = ?", openApply);
        assertOk(updateOne(code, name, cs, cpId, stage, detailId, "语音转写", "条", null, "文本情感", "条", 0));
    }

    @Test
    void baseTaskAndCustomerSettleLockBoundariesStayDecoupled() {
        String stage = "界标" + sfx;
        String cs = saveStage("界标客户" + sfx, List.of(stage));
        String name = "界标项目" + sfx;
        String created = createFlat(name, List.of(cs), List.of(
                row(cs, "语音转写", "条", null, null, 0, 0, null,
                        List.of(detail(stage, "语音转写", "条", null, 0)))));
        String code = read(created, "$.data.id", String.class);
        long pid = pidOf(code);
        String cpId = read(created, "$.data.pricingRows[0].id", String.class);
        String detailId = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        long baseId = insertBaseInfo("界标基地" + sfx);
        long taskId = insertBaseTask(pid, baseId, stage, "文本情感", "张", true);
        assertOk(updateOne(code, name, cs, cpId, stage, detailId, "语音转写", "条", null, "文本情感", "张", 0));
        jdbc.update("update base_task set deleted = false where id = ?", taskId);
        assertBlocked(updateOne(code, name, cs, cpId, stage, detailId, "语音转写", "条", null, "文本情感", "条", 0),
                "已关联未删除的基地任务");
        jdbc.update("update base_task set deleted = true where id = ?", taskId);

        long customerId = insertCustomerSettle(pid, true);
        insertCustomerSettleLine(customerId, Long.parseLong(cpId), Long.parseLong(detailId));
        assertOk(updateOne(code, name, cs, cpId, stage, detailId, "文本情感", "张", null, "语音转写", "条", 0));

        jdbc.update("update settle_customer set deleted = false where id = ?", customerId);
        assertBlocked(updateOne(code, name, cs, cpId, stage, detailId, "语音转写", "条", null, "语音转写", "条", 0),
                "已被客户结算引用");
        // 客户结算只锁客户行关键字段，执行计价明细改类型/单位仍解耦放行
        assertOk(updateOne(code, name, cs, cpId, stage, detailId, "文本情感", "张", null, "文本情感", "张", 0));
        jdbc.update("update settle_customer set deleted = true where id = ?", customerId);
        assertOk(updateOne(code, name, cs, cpId, stage, detailId, "语音转写", "条", null, "文本情感", "张", 0));
    }

    private String updateOne(String code, String name, String cs, String cpId, String stage, String detailId,
            String rowType, String rowUnit, String rowRemark, String detailType, String detailUnit, Object done) {
        return updateOne(code, name, cs, cpId, stage, detailId, rowType, rowUnit, rowRemark,
                detailType, detailUnit, done, false);
    }

    private String updateOne(String code, String name, String cs, String cpId, String stage, String detailId,
            String rowType, String rowUnit, String rowRemark, String detailType, String detailUnit,
            Object done, boolean confirm) {
        return post("/api/project/update", updateFlat(code, name, List.of(cs), List.of(
                rowWithId(cpId, cs, rowType, rowUnit, null, null, 0, 0, rowRemark,
                        List.of(detailWithId(detailId, stage, detailType, detailUnit, null, done)))), confirm));
    }

    private static void assertOk(String out) {
        assertThat(read(out, "$.code", String.class)).as(out).isEqualTo("OK");
        assertThat(String.valueOf(read(out, "$.message", String.class))).doesNotContain(OLD_MSG);
    }

    private static void assertBlocked(String out, String reason) {
        assertThat(read(out, "$.code", String.class)).as(out).isEqualTo("PRJ-0044");
        String msg = String.valueOf(read(out, "$.message", String.class));
        assertThat(msg).contains(reason).doesNotContain(OLD_MSG);
    }

    private long insertSettleApply(long pid, long supId, String supName, String code, int status, boolean deleted) {
        jdbc.update("insert into settle_apply (code, project_id, project_name, supplier_id, supplier_name, period, pay_month, "
                + "pay_way, payer_id, payer_name, status, amount_total, bonus_total, initiator_name, deleted) "
                + "values (?, ?, '测试项目', ?, ?, '2026-12', '2026-12', 3, 1, '镇江嘉创', ?, 100, 0, '管理员', ?)",
                code, pid, supId, supName, status, deleted);
        return jdbc.queryForObject("select id from settle_apply where code = ?", Long.class, code);
    }

    private void insertSettleLine(long applyId, long comboId, boolean deleted) {
        jdbc.update("insert into settle_apply_line (apply_id, combination_row_id, data_type, unit, qty, price, amount, bonus, deleted) "
                + "values (?, ?, '语音转写', '条', 10, 10, 100, 0, ?)", applyId, comboId, deleted);
    }

    private long insertCustomerSettle(long pid, boolean deleted) {
        jdbc.update("insert into settle_customer (project_id, period, start_on, end_on, amount_total, settlement_mode, deleted) "
                + "values (?, '2026-12', '2026-12-01', '2026-12-31', 100, 'detail', ?)", pid, deleted);
        return jdbc.queryForObject("select id from settle_customer where project_id = ? order by id desc limit 1", Long.class, pid);
    }

    private void insertCustomerSettleLine(long customerId, long cpId, long comboId) {
        jdbc.update("insert into settle_customer_line (customer_id, pricing_key, customer_pricing_id, combination_row_id, "
                + "data_type, unit, ar_price, qty, amount, deleted) values (?, 'k1', ?, ?, '语音转写', '条', 10, 10, 100, false)",
                customerId, cpId, comboId);
    }

    private long insertBaseInfo(String name) {
        return jdbc.queryForObject("""
                insert into base_info (dept_id, code, name, status, deleted)
                values (990003, ?, ?, 1, false)
                on conflict (dept_id) where deleted = false
                do update set code = excluded.code, name = excluded.name, status = 1, deleted = false
                returning id
                """, Long.class, "BS-" + sfx, name);
    }

    private long insertBaseTask(long pid, long baseId, String stage, String type, String unit, boolean deleted) {
        jdbc.update("insert into base_task (project_id, base_id, title, status, stage, data_type, unit, deleted) "
                + "values (?, ?, '基地任务', 1, ?, ?, ?, ?)", pid, baseId, stage, type, unit, deleted);
        return jdbc.queryForObject("select id from base_task where project_id = ? order by id desc limit 1", Long.class, pid);
    }

    private String saveStage(String name, List<String> stages) {
        String json = post("/api/pricingConfig/customerStageSave", Map.of("name", name, "stages", stages, "sortNo", 1));
        assertThat(read(json, "$.code", String.class)).as(json).isEqualTo("OK");
        return jdbc.queryForObject("select id::text from prj_customer_stage where name = ? and deleted = false", String.class, name);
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

    private static Map<String, Object> detailWithId(String id, String stage, String type, String unit, Object ap, Object dm) {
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
