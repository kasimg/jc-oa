package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;

import static org.assertj.core.api.Assertions.assertThat;

/** 计价项启停集成测试夹具: 平铺造数/启停载荷/客户结算读口/执行申请候选/台账读取。 */
abstract class PricingAvailabilitySupport extends ProjectPersonnelFixture {

    protected String pool;
    protected final String sfx = Long.toString(System.nanoTime(), 36);

    @BeforeEach
    void seedAvailabilityStubs() {
        pool = String.valueOf(personnelCustomerPool("林川"));
        ensureUser("pav_owner", "林川", "Pav123");
        jdbc.update("delete from sys_dict_data where dict_type = 'acceptStage'");
    }

    protected String saveStage(String name, List<String> stages) {
        String json = post("/api/pricingConfig/customerStageSave",
                Map.of("name", name, "stages", stages, "sortNo", 1));
        assertThat(read(json, "$.code", String.class)).as(json).isEqualTo("OK");
        return jdbc.queryForObject("select id::text from prj_customer_stage where name = ? and deleted = false",
                String.class, name);
    }

    protected String createFlat(String name, List<String> customerStages, List<Map<String, Object>> rows) {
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

    protected Map<String, Object> updateFlat(String code, String name, List<String> cs,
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

    protected static Map<String, Object> row(String cs, String type, String unit, String queue,
            Object ar, Object est, Integer people, String remark, List<Map<String, Object>> details) {
        return rowWithId(null, cs, type, unit, queue, ar, est, people, remark, details, false);
    }

    protected static Map<String, Object> rowWithId(String id, String cs, String type, String unit,
            String queue, Object ar, Object est, Integer people, String remark,
            List<Map<String, Object>> details, boolean disabled) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (id != null) {
            map.put("id", id);
        }
        map.put("customerStage", cs);
        map.put("type", type);
        map.put("unit", unit);
        map.put("queue", queue);
        map.put("ar", ar);
        map.put("est", est);
        map.put("people", people);
        map.put("remark", remark);
        map.put("disabled", disabled);
        String st = String.valueOf(details.get(0).get("_stage"));
        map.put("stages", List.of(Map.of("stage", st, "details", details.stream().map(d -> {
            Map<String, Object> c = new LinkedHashMap<>(d);
            c.remove("_stage");
            return c;
        }).toList())));
        return map;
    }

    protected static Map<String, Object> detail(String stage, String type, String unit, Object ap,
            Object doneManual) {
        return detailWithId(null, stage, type, unit, ap, doneManual, false);
    }

    protected static Map<String, Object> detailWithId(String id, String stage, String type, String unit,
            Object ap, Object doneManual, boolean disabled) {
        return detailFull(id, stage, type, unit, null, null, ap, doneManual, disabled);
    }

    protected static Map<String, Object> detailFull(String id, String stage, String type, String unit,
            String queue, String remark, Object ap, Object doneManual, boolean disabled) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (id != null) {
            map.put("id", id);
        }
        map.put("_stage", stage);
        map.put("type", type);
        map.put("unit", unit);
        map.put("queue", queue);
        map.put("remark", remark);
        map.put("ap", ap);
        map.put("doneManual", doneManual);
        map.put("disabled", disabled);
        return map;
    }

    protected static Map<String, Object> mountItem(String comboId, String type, String unit, String stage,
            Object ap) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("comboId", comboId);
        item.put("type", type);
        item.put("unit", unit);
        item.put("stage", stage);
        item.put("ap", ap);
        return item;
    }

    protected String mount(String code, long supId, String supName, List<Map<String, Object>> items) {
        insertSupplier(supId, supName);
        return post("/api/project/party-add", Map.of("id", code, "sup", "S-" + supId, "items", items));
    }

    @SuppressWarnings("unchecked")
    protected Map<String, Object> settleView(String code, String month) {
        String body = get("/api/settleCustomer?project=" + code + "&month=" + month);
        assertThat(code(body)).as(body).isEqualTo("OK");
        return read(body, "$.data.rows", Map.class);
    }

    @SuppressWarnings("unchecked")
    protected List<String> settleCandidateIds(String code, String month) {
        List<Map<String, Object>> lines = (List<Map<String, Object>>) settleView(code, month).get("lines");
        return lines.stream().map(l -> String.valueOf(l.get("customerPricingId"))).toList();
    }

    protected String applyDraft(String code, String sup, String comboId, String stage, String type,
            String unit) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("comboId", comboId);
        line.put("type", type);
        line.put("unit", unit);
        line.put("stage", stage);
        line.put("qty", 1);
        line.put("price", 1);
        line.put("amount", "");
        line.put("bonus", 0);
        line.put("note", "");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("proj", code);
        body.put("sup", sup);
        body.put("month", "2026-12");
        body.put("payMonth", "2026-12");
        body.put("payer", "镇江嘉创");
        body.put("way", "月末全付");
        body.put("asDraft", true);
        body.put("lines", List.of(line));
        return post("/api/settle/create", body);
    }

    protected List<Map<String, Object>> historyRows(String query) {
        String body = get("/api/pricingHistory" + query);
        assertThat(code(body)).as(body).isEqualTo("OK");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = read(body, "$.data.rows", List.class);
        return rows;
    }

    protected long pidOf(String code) {
        return jdbc.queryForObject("select id from prj_project where code = ?", Long.class, code);
    }

    protected long insertSettleApply(long pid, long supId, String supName, String code, int status) {
        jdbc.update("insert into settle_apply (code, project_id, project_name, supplier_id, supplier_name, "
                + "period, pay_month, pay_way, payer_id, payer_name, status, amount_total, bonus_total, "
                + "initiator_name, deleted) values (?, ?, '测试项目', ?, ?, '2026-12', '2026-12', 3, 1, "
                + "'镇江嘉创', ?, 100, 0, '管理员', false)", code, pid, supId, supName, status);
        return jdbc.queryForObject("select id from settle_apply where code = ?", Long.class, code);
    }

    protected void insertSettleLine(long applyId, long comboId) {
        jdbc.update("insert into settle_apply_line (apply_id, combination_row_id, data_type, unit, qty, "
                + "price, amount, bonus, deleted) values (?, ?, '语音转写', '条', 10, 10, 100, 0, false)",
                applyId, comboId);
    }

    protected long insertBaseInfo(String name) {
        return jdbc.queryForObject("""
                insert into base_info (dept_id, code, name, status, deleted)
                values (990001, ?, ?, 1, false)
                on conflict (dept_id) where deleted = false
                do update set code = excluded.code, name = excluded.name, status = 1, deleted = false
                returning id
                """, Long.class, "BS-" + sfx, name);
    }

    @SuppressWarnings("unchecked")
    protected static <T> List<T> list(String json, String path) {
        return read(json, path, List.class);
    }
}
