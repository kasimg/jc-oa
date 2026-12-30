package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 计价配置新逻辑下游全链用例共用夹具 (2026-12-16): 平铺项目/供应商计价/结算发起三形载荷、
 * 客户商务池与冒烟账号种子、串场字段; 供 {@link PricingChainTest} 与 {@link PricingChainGateTest}
 * 共用 (照 {@link ProjectPersonnelFixture} 同域夹具类先例)。
 */
abstract class PricingChainSupport extends SettleTestSupport {

    protected String pool;
    protected String sfx;
    protected String name;
    protected String s1;
    protected String s2;
    protected String s3;
    protected String csA;
    protected String csB;
    protected String projCode;
    protected String comboA1;
    protected String comboA2;
    protected String comboB;

    @BeforeEach
    void seedChainCustomer() {
        sfx = Long.toString(System.nanoTime(), 36);
        jdbc.update("delete from pricing_history where source_doc_code like 'SA-%'");
        jdbc.update("delete from sys_dict_data where dict_type = 'acceptStage'");
        jdbc.update("insert into cus_customer (name, code, biz_owners, biz_owner)"
                + " select '计价链客户', 'PC-CHAIN', ?, ? where not exists"
                + " (select 1 from cus_customer where code = 'PC-CHAIN')", SMOKE_NAME, SMOKE_NAME);
        jdbc.update("update cus_customer set biz_owners = ?, biz_owner = ? where code = 'PC-CHAIN'",
                SMOKE_NAME, SMOKE_NAME);
        pool = jdbc.queryForObject("select id::text from cus_customer where code = 'PC-CHAIN'", String.class);
        insertSup(9101, "计价链供应商", "张三", "4402****9101");
    }

    protected String saveStage(String stageName, List<String> stages) {
        String json = post("/api/pricingConfig/customerStageSave",
                Map.of("name", stageName, "stages", stages, "sortNo", 1));
        assertThat(code(json)).as(json).isEqualTo("OK");
        return jdbc.queryForObject("select id::text from prj_customer_stage where name = ? and deleted = false",
                String.class, stageName);
    }

    protected String createFlat(String projName, List<String> customerStages,
            List<Map<String, Object>> rows) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", projName);
        body.put("customer", pool);
        body.put("pms", List.of("沈枭雄"));
        body.put("bizOwners", List.of(SMOKE_NAME));
        body.put("started", "2026-09-01");
        body.put("customerStages", customerStages);
        body.put("pricingRows", rows);
        return post("/api/project/create", body);
    }

    protected String updateFlat(String code, String projName, List<String> customerStages,
            List<Map<String, Object>> rows) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("name", projName);
        body.put("pm", "沈枭雄");
        body.put("started", "2026-09-01");
        body.put("customer", pool);
        body.put("customerStages", customerStages);
        body.put("pricingRows", rows);
        body.put("reason", "计价测试调价");
        return post("/api/project/update", body);
    }

    protected Map<String, Object> rowA(Object apS1, Object doneS1, Object apS2, Object doneS2) {
        return row(csA, "语音转写", "条", "加急", 10, 100, 12, "链路备注",
                List.of(price(s1, apS1, doneS1), price(s2, apS2, doneS2)));
    }

    protected Map<String, Object> rowB() {
        return row(csB, "文本情感", "张", null, 8, 50, 3, null, List.of(price(s3, 5, 1)));
    }

    protected Map<String, Object> applyBody(Map<String, Object> line) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("proj", projCode);
        body.put("sup", "S-9101");
        body.put("month", "2026-09");
        body.put("payMonth", "2026-09");
        body.put("payer", "镇江嘉创");
        body.put("way", "月末全付");
        body.put("lines", List.of(line));
        body.put("asDraft", false);
        return body;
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

    protected static Map<String, Object> price(String stage, Object ap, Object doneManual) {
        return Map.of("stage", stage, "ap", ap, "doneManual", doneManual);
    }

    protected static Map<String, Object> item(String comboId, String stage, Object ap) {
        return Map.of("comboId", comboId, "type", "语音转写", "unit", "条", "stage", stage, "ap", ap);
    }

    protected static Map<String, Object> line(String comboId, String type, String unit, String stage,
            Object qty, Object price) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("comboId", comboId);
        map.put("type", type);
        map.put("unit", unit);
        map.put("stage", stage);
        map.put("qty", qty);
        map.put("price", price);
        map.put("amount", "");
        map.put("bonus", 0);
        map.put("note", "");
        return map;
    }

    protected static <T> T read(String json, String path, Class<T> type) {
        return JsonPath.parse(json).read(path, type);
    }

    @SuppressWarnings("unchecked")
    protected static <T> List<T> list(String json, String path) {
        return read(json, path, List.class);
    }

    @SuppressWarnings("unchecked")
    protected static Map<String, Object> mapAt(String json, String path) {
        return read(json, path, Map.class);
    }
}
