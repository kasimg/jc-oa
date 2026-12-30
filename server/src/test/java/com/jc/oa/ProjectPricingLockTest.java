package com.jc.oa;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 计价配置双侧解耦锁定与单源下发 HTTP 端到端集成测试 (ADR 0011).
 */
public class ProjectPricingLockTest extends ProjectPersonnelFixture {

    private String pool;
    private final String sfx = Long.toString(System.nanoTime(), 36);

    @BeforeEach
    void seedStubs() {
        pool = String.valueOf(personnelCustomerPool("林川"));
        jdbc.update("delete from sys_dict_data where dict_type = 'acceptStage'");
    }

    @Test
    void zeroQtyMountedDetailAllowsTypeEditWithoutClearingPriceAndUnitEditRequiresConfirm() {
        String stage = "锁标" + sfx;
        String cs = saveStage("锁标客户" + sfx, List.of(stage));
        String created = createFlat("零量挂载项目" + sfx, List.of(cs), List.of(
                row(cs, "语音转写", "条", null, 10, 100, 2, null, List.of(detail(stage, "语音转写", "条", 5, 0)))));
        String code = read(created, "$.data.id", String.class);
        long pid = pidOf(code);
        String cpId = read(created, "$.data.pricingRows[0].id", String.class);
        String detailId = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        String mounted = mountAndAssertLockDto(code, detailId, stage);
        assertThat(mounted).contains(code);
        assertTypeEditKeepsPrice(code, cs, cpId, detailId, stage);
        assertUnitEditNeedsConfirmAndResets(code, pid, cs, cpId, detailId, stage);
        assertDeleteMountedBlocked(code, cs, cpId, stage);
    }

    private String mountAndAssertLockDto(String code, String detailId, String stage) {
        insertSupplier(8801, "挂载甲" + sfx);
        grantPortal(8801, "挂载甲" + sfx);
        String mounted = post("/api/project/party-add", Map.of("id", code, "sup", "S-8801",
                "items", List.of(Map.of("comboId", detailId, "type", "语音转写", "unit", "条", "stage", stage, "ap", 3))));
        assertThat(read(mounted, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(mounted, "$.data.pricingRows[0].keyLocked", Boolean.class)).isFalse();
        assertThat(read(mounted, "$.data.pricingRows[0].deleteLocked", Boolean.class)).isTrue();
        assertThat(read(mounted, "$.data.pricingRows[0].stages[0].details[0].keyLocked", Boolean.class)).isFalse();
        assertThat(read(mounted, "$.data.pricingRows[0].stages[0].details[0].deleteLocked", Boolean.class)).isTrue();
        assertThat(list(mounted, "$.data.pricingRows[0].stages[0].details[0].pricedSuppliers")).containsExactly("挂载甲" + sfx);
        assertThat(read(mounted, "$.data.parties[0].supAccount", Boolean.class)).isTrue();
        assertThat(read(mounted, "$.data.parties[0].items[0].unmountLocked", Boolean.class)).isFalse();
        return mounted;
    }

    private void assertTypeEditKeepsPrice(String code, String cs, String cpId, String detailId, String stage) {
        String out = post("/api/project/update", updateFlat(code, "零量挂载项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "文本情感", "条", null, 10, 100, 2, null,
                        List.of(detailWithId(detailId, stage, "文本情感", "条", 5, 0)))), false));
        assertThat(read(out, "$.code", String.class)).as(out).isEqualTo("OK");
        assertThat(read(out, "$.data.pricingRows[0].type", String.class)).isEqualTo("文本情感");
        assertThat(read(out, "$.data.parties[0].items[0].type", String.class)).isEqualTo("文本情感");
        assertThat(read(out, "$.data.parties[0].items[0].ap", String.class)).isEqualTo("3");
        assertThat(list(out, "$.data.parties[0].items[0].ranges")).hasSize(1);
    }

    private void assertUnitEditNeedsConfirmAndResets(String code, long pid, String cs, String cpId, String detailId, String stage) {
        String need = post("/api/project/update", updateFlat(code, "零量挂载项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "文本情感", "条", null, 10, 100, 2, null,
                        List.of(detailWithId(detailId, stage, "文本情感", "张", 5, 0)))), false));
        assertThat(read(need, "$.code", String.class)).isEqualTo("PRJ-0076");
        assertThat(read(need, "$.message", String.class)).contains("挂载甲" + sfx);
        String ok = post("/api/project/update", updateFlat(code, "零量挂载项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "文本情感", "条", null, 10, 100, 2, null,
                        List.of(detailWithId(detailId, stage, "文本情感", "张", 5, 0)))), true));
        assertThat(read(ok, "$.code", String.class)).as(ok).isEqualTo("OK");
        assertThat(read(ok, "$.data.parties[0].items[0].unit", String.class)).isEqualTo("张");
        assertThat(read(ok, "$.data.parties[0].items[0].ap", Object.class)).isNull();
        assertThat(list(ok, "$.data.parties[0].items[0].ranges")).isEmpty();
        assertThat(jdbc.queryForObject("select ap_price from prj_pricing where project_id = ? and supplier_id = 8801 and deleted = false",
                BigDecimal.class, pid)).isNull();
        assertThat(jdbc.queryForObject("select count(*) from prj_change_log where project_id = ? and detail like '%清空%'",
                Long.class, pid)).isGreaterThan(0L);
        assertThat(jdbc.queryForObject("select count(*) from pricing_history where project_id = ? and change_reason like '%计价单位%'",
                Long.class, pid)).isGreaterThan(0L);
    }

    private void assertDeleteMountedBlocked(String code, String cs, String cpId, String stage) {
        String out = post("/api/project/update", updateFlat(code, "零量挂载项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "文本情感", "条", null, 10, 100, 2, null,
                        List.of(detail(stage, "语音转写", "张", 5, 0)))), false));
        assertThat(read(out, "$.code", String.class)).isEqualTo("PRJ-0044");
        assertThat(read(out, "$.message", String.class)).contains("挂载甲" + sfx)
                .doesNotContain("请先");
    }

    @Test
    void customerSettleLocksOnlyCustomerRowKeyAndDraftReturnedDoNotLockExecDetail() {
        String stage = "解耦" + sfx;
        String cs = saveStage("解耦客户" + sfx, List.of(stage));
        String created = createFlat("客户锁与草稿项目" + sfx, List.of(cs), List.of(
                row(cs, "语音转写", "条", null, 10, 100, 2, null, List.of(detail(stage, "语音转写", "条", 5, 0)))));
        String code = read(created, "$.data.id", String.class);
        long pid = pidOf(code);
        String cpId = read(created, "$.data.pricingRows[0].id", String.class);
        String detailId = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        insertSupplier(8802, "草稿商" + sfx);
        insertSettleLine(insertSettleApply(pid, 8802, "草稿商" + sfx, "SA-LCK-D1", 0), Long.parseLong(detailId));
        insertSettleLine(insertSettleApply(pid, 8802, "草稿商" + sfx, "SA-LCK-R1", 6), Long.parseLong(detailId));
        String ok = post("/api/project/update", updateFlat(code, "客户锁与草稿项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "语音转写", "条", null, 10, 100, 2, null,
                        List.of(detailWithId(detailId, stage, "语音转写", "张", 5, 0)))), false));
        assertThat(read(ok, "$.code", String.class)).as(ok).isEqualTo("OK");
        insertCustomerSettleLine(insertCustomerSettle(pid), Long.parseLong(cpId), Long.parseLong(detailId));
        assertCustomerRowLock(code, cs, cpId, detailId, stage);
    }

    private void assertCustomerRowLock(String code, String cs, String cpId, String detailId, String stage) {
        String blocked = post("/api/project/update", updateFlat(code, "客户锁与草稿项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "文本情感", "条", null, 10, 100, 2, null,
                        List.of(detailWithId(detailId, stage, "语音转写", "张", 5, 0)))), false));
        assertThat(read(blocked, "$.code", String.class)).isEqualTo("PRJ-0044");
        assertThat(read(blocked, "$.message", String.class)).contains("客户结算");
        String ok = post("/api/project/update", updateFlat(code, "客户锁与草稿项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "语音转写", "条", "新队列", 12, 200, 5, "新备注",
                        List.of(detailWithId(detailId, stage, "语音转写", "张", 5, 0)))), false));
        assertThat(read(ok, "$.code", String.class)).as(ok).isEqualTo("OK");
        assertThat(read(ok, "$.data.pricingRows[0].keyLocked", Boolean.class)).isTrue();
    }

    @Test
    void activeSettleAndBaseTaskLockExecDetail() {
        String stage = "任标" + sfx;
        String cs = saveStage("任标客户" + sfx, List.of(stage));
        String created = createFlat("业务锁项目" + sfx, List.of(cs), List.of(
                row(cs, "语音转写", "条", null, 10, 100, 2, null, List.of(
                        detail(stage, "语音转写", "条", 5, 0), detail(stage, "文本情感", "张", 4, 0)))));
        String code = read(created, "$.data.id", String.class);
        long pid = pidOf(code);
        String cpId = read(created, "$.data.pricingRows[0].id", String.class);
        String d1 = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        String d2 = read(created, "$.data.pricingRows[0].stages[0].details[1].id", String.class);
        insertSupplier(8803, "审批商" + sfx);
        insertSettleLine(insertSettleApply(pid, 8803, "审批商" + sfx, "SA-LCK-A1", 1), Long.parseLong(d1));
        jdbc.update("insert into base_task (project_id, base_id, title, status, stage, data_type, unit, deleted) "
                + "values (?, ?, '基地任务1', 1, ?, '文本情感', '张', false)", pid, insertBaseInfo("基地" + sfx), stage);
        assertThat(read(post("/api/project/update", updateFlat(code, "业务锁项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "语音转写", "条", null, 10, 100, 2, null, List.of(
                        detailWithId(d1, stage, "语音转写", "张", 5, 0),
                        detailWithId(d2, stage, "文本情感", "张", 4, 0)))), false)), "$.message", String.class)).contains("结算申请");
        assertThat(read(post("/api/project/update", updateFlat(code, "业务锁项目" + sfx, List.of(cs), List.of(
                rowWithId(cpId, cs, "语音转写", "条", null, 10, 100, 2, null, List.of(
                        detailWithId(d1, stage, "语音转写", "条", 5, 0),
                        detailWithId(d2, stage, "文本情感", "条", 4, 0)))), false)), "$.message", String.class)).contains("基地任务");
    }

    @Test
    void supplierUnmountBlockedByUnsettledAppliesAndAllowedAfterAllSettled() {
        String stage = "解绑" + sfx;
        String cs = saveStage("解绑客户" + sfx, List.of(stage));
        String created = createFlat("解绑项目" + sfx, List.of(cs), List.of(
                row(cs, "语音转写", "条", null, 10, 100, 2, null, List.of(detail(stage, "语音转写", "条", 5, 0)))));
        String code = read(created, "$.data.id", String.class);
        String detailId = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        insertSupplier(8804, "解绑商" + sfx);
        post("/api/project/party-add", Map.of("id", code, "sup", "S-8804",
                "items", List.of(Map.of("comboId", detailId, "type", "语音转写", "unit", "条", "stage", stage, "ap", 3))));
        long applyId = insertSettleApply(pidOf(code), 8804, "解绑商" + sfx, "SA-UM-1", 0);
        insertSettleLine(applyId, Long.parseLong(detailId));
        // ADR-0022: 草稿不锁取消挂载; 进入审批中 (status=1) 及已回退 (status=6) 才锁
        assertThat(read(post("/api/project/urge", Map.of("id", code, "sup", "S-8804")),
                "$.data.parties[0].items[0].unmountLocked", Boolean.class)).isFalse();
        jdbc.update("update settle_apply set status = 1 where id = ?", applyId);
        assertThat(read(post("/api/project/pricing-save", Map.of("id", code, "sup", "S-8804", "items", List.of(),
                "reason", "取消挂载")), "$.code", String.class)).isEqualTo("PRJ-0077");
        jdbc.update("update settle_apply set status = 6 where id = ?", applyId);
        assertThat(read(post("/api/project/pricing-save", Map.of("id", code, "sup", "S-8804", "items", List.of(),
                "reason", "取消挂载")), "$.message", String.class)).contains("已回退");
        jdbc.update("update settle_apply set status = 5 where id = ?", applyId);
        assertThat(read(post("/api/project/urge", Map.of("id", code, "sup", "S-8804")),
                "$.data.parties[0].items[0].unmountLocked", Boolean.class)).isFalse();
        assertThat(list(post("/api/project/pricing-save", Map.of("id", code, "sup", "S-8804", "items", List.of(),
                "reason", "取消挂载")), "$.data.parties")).isEmpty();
    }

    private void grantPortal(long supId, String name) {
        String uname = String.format("s%04d", supId);
        jdbc.update("delete from sys_user where username = ?", uname);
        jdbc.update("insert into sys_user (username, nickname, password, user_type, status, deleted) values (?, ?, 'pwd', 1, 0, false)", uname, name);
    }

    private long insertSettleApply(long pid, long supId, String supName, String code, int status) {
        jdbc.update("insert into settle_apply (code, project_id, project_name, supplier_id, supplier_name, period, pay_month, "
                + "pay_way, payer_id, payer_name, status, amount_total, bonus_total, initiator_name, deleted) "
                + "values (?, ?, '测试项目', ?, ?, '2026-12', '2026-12', 3, 1, '镇江嘉创', ?, 100, 0, '管理员', false)",
                code, pid, supId, supName, status);
        return jdbc.queryForObject("select id from settle_apply where code = ?", Long.class, code);
    }

    private void insertSettleLine(long applyId, long comboId) {
        jdbc.update("insert into settle_apply_line (apply_id, combination_row_id, data_type, unit, qty, price, amount, bonus, deleted) "
                + "values (?, ?, '语音转写', '条', 10, 10, 100, 0, false)", applyId, comboId);
    }

    private long insertCustomerSettle(long pid) {
        jdbc.update("insert into settle_customer (project_id, period, start_on, end_on, amount_total, settlement_mode, deleted) "
                + "values (?, '2026-12', '2026-12-01', '2026-12-31', 100, 'detail', false)", pid);
        return jdbc.queryForObject("select id from settle_customer where project_id = ? and deleted = false limit 1", Long.class, pid);
    }

    private void insertCustomerSettleLine(long customerId, long cpId, long comboId) {
        jdbc.update("insert into settle_customer_line (customer_id, pricing_key, customer_pricing_id, combination_row_id, "
                + "data_type, unit, ar_price, qty, amount, deleted) values (?, 'k1', ?, ?, '语音转写', '条', 10, 10, 100, false)",
                customerId, cpId, comboId);
    }

    private long insertBaseInfo(String name) {
        return jdbc.queryForObject("""
                insert into base_info (dept_id, code, name, status, deleted)
                values (990001, ?, ?, 1, false)
                on conflict (dept_id) where deleted = false
                do update set code = excluded.code, name = excluded.name, status = 1, deleted = false
                returning id
                """, Long.class, "BS-" + sfx, name);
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
