package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 历史计价台账集成测试夹具 · 链式造数部分 (ticket 06):
 * 平铺项目/供应商时段参考价/执行结算申请/旧记录桩与期间 id 帮手.
 */
@SuppressWarnings("unchecked")
abstract class PricingHistoryChainTestSupport extends PricingHistoryTestSupport {

    protected String createFlatProject(String name, long customerId, List<String> stageIds,
            List<Map<String, Object>> rows) {
        return createFlatProjectAs(name, customerId, stageIds, rows, PH_PM_NICK, PH_BIZ_NICK);
    }

    protected String createFlatProjectAs(String name, long customerId, List<String> stageIds,
            List<Map<String, Object>> rows, String pmNick, String bizNick) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("customer", String.valueOf(customerId));
        body.put("pms", List.of(pmNick));
        body.put("bizOwners", bizNick == null ? List.of() : List.of(bizNick));
        body.put("started", "2026-09-01");
        body.put("customerStages", stageIds);
        body.put("pricingRows", rows);
        return post("/api/project/create", body);
    }

    protected String updateFlatProject(String code, String name, long customerId, List<String> stageIds,
            List<Map<String, Object>> rows) {
        return updateFlatProject(code, name, customerId, stageIds, rows, null);
    }

    protected String updateFlatProject(String code, String name, long customerId, List<String> stageIds,
            List<Map<String, Object>> rows, String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("name", name);
        body.put("pm", PH_PM_NICK);
        body.put("bizOwners", List.of(PH_BIZ_NICK));
        body.put("started", "2026-09-01");
        body.put("customer", String.valueOf(customerId));
        body.put("customerStages", stageIds);
        body.put("pricingRows", rows);
        if (reason != null) {
            body.put("reason", reason);
        }
        return post("/api/project/update", body);
    }

    protected static Map<String, Object> row(String customerStage, String type, String unit, String queue,
            Object ar, Object est, Integer people, String remark, List<Map<String, Object>> stagePrices) {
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

    protected static Map<String, Object> stagePrice(String stage, Object ap, Object doneManual) {
        return Map.of("stage", stage, "ap", ap, "doneManual", doneManual);
    }

    /** 客户计价行 + 自定义执行计价明细 (两侧独立类型/单位/队列/备注/参考价) */
    protected static Map<String, Object> detailRow(String customerStage, String type, String unit,
            String queue, Object ar, Object est, Integer people, String remark, String stage,
            List<Map<String, Object>> details) {
        Map<String, Object> row = row(customerStage, type, unit, queue, ar, est, people, remark, List.of());
        row.put("stages", List.of(Map.of("stage", stage, "details", details)));
        return row;
    }

    protected static Map<String, Object> detail(String type, String unit, String queue, String remark,
            Object ap, Object doneManual) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", type);
        map.put("unit", unit);
        map.put("queue", queue);
        map.put("remark", remark);
        map.put("ap", ap);
        map.put("doneManual", doneManual);
        return map;
    }

    protected String rangeSave(String session, String projCode, String supCode, String type,
            String unit, String stage, Integer idx, Object ap, String from, String to, String note) {
        return rangeSave(session, projCode, supCode, type, unit, stage, idx, ap, from, to, note, null);
    }

    protected String rangeSave(String session, String projCode, String supCode, String type,
            String unit, String stage, Integer idx, Object ap, String from, String to, String note,
            String reason) {
        Map<String, Object> combo = new LinkedHashMap<>();
        combo.put("type", type);
        combo.put("unit", unit);
        combo.put("stage", stage);
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("ap", ap);
        range.put("ar", null);
        range.put("from", from);
        range.put("to", to);
        range.put("note", note);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", projCode);
        body.put("sup", supCode);
        body.put("combo", combo);
        body.put("range", range);
        if (idx != null) {
            body.put("idx", idx);
        }
        if (reason != null) {
            body.put("reason", reason);
        }
        return postAs(session, "/api/project/range-save", body);
    }

    protected static Map<String, Object> settleLine(String comboId, String type, String unit, String stage,
            Object qty, Object price, Object listPrice, Object coef, Object bonus, Object amount,
            Boolean amountEdited, String note) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("comboId", comboId);
        line.put("type", type);
        line.put("unit", unit);
        line.put("stage", stage);
        line.put("qty", qty);
        line.put("price", price);
        line.put("amount", amount == null ? "" : amount);
        line.put("coef", coef);
        line.put("listPrice", listPrice == null ? "" : listPrice);
        line.put("priceEdited", false);
        line.put("amountEdited", amountEdited == null ? false : amountEdited);
        line.put("bonus", bonus == null ? 0 : bonus);
        line.put("note", note == null ? "" : note);
        return line;
    }

    protected Map<String, Object> settleApplyBody(String projCode, String supCode, String month,
            List<Map<String, Object>> lines) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("proj", projCode);
        body.put("sup", supCode);
        body.put("month", month);
        body.put("payMonth", month);
        body.put("payer", "镇江嘉创");
        body.put("way", "月末全付");
        body.put("note", "");
        body.put("asDraft", false);
        body.put("lines", lines);
        return body;
    }

    protected String applyIdOf(String body) {
        assertThat(code(body)).as(body).isEqualTo("OK");
        return read(body, "$.data.id", String.class);
    }

    protected String periodIdOf(String body) {
        assertThat(code(body)).as(body).isEqualTo("OK");
        List<Map<String, Object>> periods = ((List<Map<String, Object>>) dataOf(body).get("periods"));
        return String.valueOf(periods.get(0).get("id"));
    }

    protected void insertLegacyApply(long id, String code, long projectId, long supplierId,
            String supplierName, long lineId) {
        jdbc.update("""
                insert into settle_apply (id, code, project_id, project_name, supplier_id, supplier_name,
                    period, pay_month, pay_way, payer_id, payer_name, status, version, amount_total,
                    bonus_total, initiator_name, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?, '历史项目', ?, ?, '2026-12', '2026-12', 3, 1, '镇江嘉创', 1, 1,
                    1.00, 0, '旧发起人', ?, now(), now())
                """, id, code, projectId, supplierId, supplierName, smokeUserId);
        jdbc.update("""
                insert into settle_apply_line (id, apply_id, data_type, unit, qty, price, amount, bonus, coef)
                OVERRIDING SYSTEM VALUE values (?, ?, '语音转写', '条', 1, 1.00, 1.00, 0, 100)
                """, lineId, id);
    }
}
