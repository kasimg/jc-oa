package com.jc.oa;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 01 计价修改与调价历史集成测试夹具: 报价项目/更新报文/区间报文/供应商价与历史查询帮手. */
@SuppressWarnings("unchecked")
abstract class PricingChangeHistoryTestSupport extends PricingHistoryChainTestSupport {

    protected record Quote(String projCode, String cpId, String detailId, String stage, long custId, long pid) {
    }

    protected Quote createQuote(String tag, Object ar, Object detailAp, String queue, String remark) {
        String sfx = Long.toString(System.nanoTime(), 36) + tag;
        long custId = insertPricingCustomer("PC-" + sfx, "调价客户" + sfx, "数据标注");
        String stage = "调价环节" + sfx;
        String stageId = createStage(stage, List.of("标注"));
        String created = createFlatProject("调价工程" + sfx, custId, List.of(stageId),
                List.of(detailRow(stageId, "语音转写", "条", queue, ar, 100, 2, remark, "标注",
                        List.of(detail("语音转写", "条", queue, remark, detailAp, 0)))));
        assertThat(code(created)).as(created).isEqualTo("OK");
        String projCode = read(created, "$.data.id", String.class);
        long pid = jdbc.queryForObject("select id from prj_project where code = ?", Long.class, projCode);
        return new Quote(projCode, read(created, "$.data.pricingRows[0].id", String.class),
                read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class),
                stageId, custId, pid);
    }

    protected Map<String, Object> updateMap(Quote q, String name, Object ar, Object ap, String queue,
            String remark, String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", q.projCode());
        body.put("name", name);
        body.put("pm", PH_PM_NICK);
        body.put("bizOwners", List.of(PH_BIZ_NICK));
        body.put("started", "2026-09-01");
        body.put("customer", String.valueOf(q.custId()));
        body.put("customerStages", List.of(q.stage()));
        Map<String, Object> row = detailRow(q.stage(), "语音转写", "条", queue, ar, 100, 2, remark,
                "标注", List.of(detail("语音转写", "条", queue, remark, ap, 0)));
        row.put("id", q.cpId());
        List<Map<String, Object>> stages = (List<Map<String, Object>>) row.get("stages");
        Map<String, Object> detail = ((List<Map<String, Object>>) stages.get(0).get("details")).get(0);
        detail.put("id", q.detailId());
        detail.put("comboId", q.detailId());
        body.put("pricingRows", List.of(row));
        if (reason != null) {
            body.put("reason", reason);
        }
        return body;
    }

    protected String updateQuote(Quote q, Object ar, Object ap, String queue, String remark, String reason) {
        return post("/api/project/update", updateMap(q, "调价工程" + q.projCode(), ar, ap, queue, remark, reason));
    }

    protected Map<String, Object> projectPricingRow(long pid) {
        return jdbc.queryForMap("""
                select ar_price, queue, remark from prj_customer_pricing
                 where project_id = ? and deleted = false order by id limit 1
                """, pid);
    }

    protected BigDecimal projectExecAp(long pid) {
        return jdbc.queryForObject("""
                select ap_price from prj_pricing
                 where project_id = ? and supplier_id is null and deleted = false order by id limit 1
                """, BigDecimal.class, pid);
    }

    protected Map<String, Object> priceChange(String projCode, String side, String field) {
        return historyRows(cookie, "?entryKind=price_change&project=" + projCode + "&side=" + side).stream()
                .filter(r -> field.equals(r.get("priceField"))).findFirst().orElseThrow();
    }

    protected Map<String, Object> detailItem(Quote q, Object ap) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("comboId", q.detailId());
        item.put("type", "语音转写");
        item.put("unit", "条");
        item.put("stage", "标注");
        item.put("ap", ap);
        return item;
    }

    protected Map<String, Object> comboOf(Quote q) {
        return Map.of("comboId", q.detailId(), "type", "语音转写", "unit", "条", "stage", "标注");
    }

    protected Map<String, Object> rangeBody(String ap, String from, String to, String note) {
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("ap", ap);
        range.put("ar", null);
        range.put("from", from);
        range.put("to", to);
        range.put("note", note);
        return range;
    }

    protected String addSupplier(Quote q, String supCode, Object ap) {
        return post("/api/project/party-add", Map.of("id", q.projCode(), "sup", supCode,
                "items", List.of(detailItem(q, ap))));
    }

    protected String pricingSave(Quote q, String supCode, Object ap, String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", q.projCode());
        body.put("sup", supCode);
        body.put("items", List.of(detailItem(q, ap)));
        if (reason != null) {
            body.put("reason", reason);
        }
        return post("/api/project/pricing-save", body);
    }

    protected String rangeSave(Quote q, String supCode, String ap, Integer idx, String note, String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", q.projCode());
        body.put("sup", supCode);
        body.put("combo", comboOf(q));
        body.put("range", rangeBody(ap, "2026-01-01", "2099-12-31", note));
        if (idx != null) {
            body.put("idx", idx);
        }
        if (reason != null) {
            body.put("reason", reason);
        }
        return post("/api/project/range-save", body);
    }

    protected String rangeDel(Quote q, String supCode, Integer idx, String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", q.projCode());
        body.put("sup", supCode);
        body.put("combo", comboOf(q));
        body.put("idx", idx);
        if (reason != null) {
            body.put("reason", reason);
        }
        return post("/api/project/range-del", body);
    }

    protected BigDecimal supplierAp(long pid, long supId) {
        return jdbc.queryForObject("""
                select ap_price from prj_pricing
                 where project_id = ? and supplier_id = ? and deleted = false order by id desc limit 1
                """, BigDecimal.class, pid, supId);
    }

    protected List<Map<String, Object>> supplierRanges(long pid, long supId) {
        String json = jdbc.queryForObject("""
                select ranges::text from prj_pricing
                 where project_id = ? and supplier_id = ? and deleted = false order by id desc limit 1
                """, String.class, pid, supId);
        return com.jc.oa.common.base.handler.OaJsonb.readList(json);
    }
}
