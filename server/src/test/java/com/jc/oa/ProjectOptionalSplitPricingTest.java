package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 项目宽屏计价配置与可选拆分 · 后端 HTTP 集成测试 */
@SuppressWarnings("unchecked")
class ProjectOptionalSplitPricingTest extends SettleCustomerTestSupport {

    private String pool;
    private final String sfx = Long.toString(System.nanoTime(), 36);

    @BeforeEach
    void init() {
        pool = String.valueOf(customerPool("林川"));
        jdbc.update("delete from sys_dict_data where dict_type = 'acceptStage'");
        for (String[] pair : List.of(new String[]{"数据采集", "1"}, new String[]{"标注", "2"},
                new String[]{"质检", "3"}, new String[]{"验收", "4"})) {
            jdbc.update("insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort, status) "
                    + "values ('acceptStage', ?, ?, ?::int, 0)", pair[0], pair[0], pair[1]);
        }
    }

    @Test
    void emptyPartialAndNonPresetStagesSaveWithoutBackfillAndRejectBadInput() {
        String csA = saveStage("数据采集+标注" + sfx, List.of("数据采集", "标注"));
        assertEmptyProjectBlocksMountAndSettle(csA);
        assertPartialAndNonPresetKeepConfigOnBaseEdit(csA);
        assertInvalidStageAndDupDetailRejected(csA);
    }

    @Test
    void sharedStageAcrossSourcesKeepsIndependentPricesAndAttributesSummaryCorrectly() {
        String csA = saveStage("数据采集+标注" + sfx, List.of("数据采集", "标注"));
        String csB = saveStage("质检+验收" + sfx, List.of("质检", "验收"));
        String[] ids = createTwoSharedSources(csA, csB);
        assertWrongSourceAndIndependentReprice(ids[0], csA, csB, ids[1], ids[2], ids[3], ids[4]);
        seedAndAssertSummaryAttribution(ids[0], pidOf(ids[0]), csA, csB, ids[1], ids[2], ids[3], ids[4]);
    }

    @Test
    void removingLastUnprotectedDetailSavesEmptyConfig() {
        String csA = saveStage("移除末条" + sfx, List.of("标注", "质检"));
        String createJson = post("/api/project/create", createBody("移除末条项目" + sfx,
                List.of(csA), List.of(row(null, csA, "语音转写", "条", "10",
                        List.of(stage("质检", List.of(detail(null, "语音转写", "条", null, null, "1.20"))))))));
        assertThat(read(createJson, "$.code", String.class)).isEqualTo("OK");
        String code = read(createJson, "$.data.id", String.class);
        String cp1 = read(createJson, "$.data.pricingRows[0].customerPricingId", String.class);
        String upd = post("/api/project/update", updateBody(code, "移除末条项目" + sfx,
                List.of(csA), List.of(row(cp1, csA, "语音转写", "条", "10", List.of()))));
        assertThat(read(upd, "$.code", String.class)).as(upd).isEqualTo("OK");
        assertThat(readList(upd, "$.data.pricingRows[0].stages")).isEmpty();
        assertThat(readList(upd, "$.data.stages")).isEmpty();
    }

    private void assertEmptyProjectBlocksMountAndSettle(String csA) {
        String emptyJson = post("/api/project/create", createBody("空执行明细" + sfx,
                List.of(csA), List.of(row(null, csA, "语音转写", "条", "10", List.of()))));
        assertThat(read(emptyJson, "$.code", String.class)).as(emptyJson).isEqualTo("OK");
        String emptyCode = read(emptyJson, "$.data.id", String.class);
        assertThat(readList(emptyJson, "$.data.pricingRows[0].stages")).isEmpty();
        assertThat(readList(getProject(emptyCode), "$.pricingRows[0].stages")).isEmpty();
        assertThat(readList(getProject(emptyCode), "$.pricingRows[0].stages")).isEmpty();
        assignProjectOwners(pidOf(emptyCode));
        insertSecondSup(9701, "零明细供应商" + sfx, "零联系人", "4402****9701");
        assertThat(read(post("/api/project/party-add", Map.of("id", emptyCode, "sup", "S-9701")),
                "$.code", String.class)).isEqualTo("PRJ-0033");
        String settleResp = post("/api/settle/create", Map.of("proj", emptyCode, "sup", "S-9701",
                "month", "2026-12", "payMonth", "2026-12", "payer", "镇江嘉创", "way", "月末全付",
                "asDraft", true, "lines", List.of(Map.of("type", "语音转写", "unit", "条", "stage", "标注", "qty", 1))));
        assertThat(read(settleResp, "$.code", String.class)).isIn("STL-0020", "STL-0025");
    }

    private void assertPartialAndNonPresetKeepConfigOnBaseEdit(String csA) {
        String partial = post("/api/project/create", createBody("部分与预设外" + sfx,
                List.of(csA), List.of(row(null, csA, "语音转写", "条", "10",
                        List.of(stage("标注", List.of(detail(null, "语音转写", "条", null, null, "1.10"))),
                                stage("质检", List.of(detail(null, "语音转写", "条", null, null, "1.20"))))))));
        assertThat(read(partial, "$.code", String.class)).as(partial).isEqualTo("OK");
        String partialCode = read(partial, "$.data.id", String.class);
        assertThat(readList(partial, "$.data.pricingRows[0].stages"))
                .extracting(m -> m.get("stage")).containsExactly("标注", "质检");
        assertThat(read(partial, "$.data.stages", List.class)).containsExactly("标注", "质检");
        String baseOnly = post("/api/project/update", Map.of("id", partialCode,
                "name", "部分与预设外改名" + sfx, "started", "2026-09-01", "customer", pool));
        assertThat(read(baseOnly, "$.code", String.class)).as(baseOnly).isEqualTo("OK");
        assertThat(readList(baseOnly, "$.data.pricingRows[0].stages"))
                .extracting(m -> m.get("stage")).containsExactly("标注", "质检");
    }

    private void assertInvalidStageAndDupDetailRejected(String csA) {
        String badStage = post("/api/project/create", createBody("非法环节" + sfx,
                List.of(csA), List.of(row(null, csA, "语音转写", "条", "10",
                        List.of(stage("不存在工序", List.of(detail(null, "语音转写", "条", null, null, "1.00"))))))));
        assertThat(read(badStage, "$.code", String.class)).isEqualTo("PRJ-0055");
        String dupDetail = post("/api/project/create", createBody("重复明细" + sfx,
                List.of(csA), List.of(row(null, csA, "语音转写", "条", "10",
                        List.of(stage("质检", List.of(
                                detail(null, "语音转写", "条", "Q1", "R1", "1.20"),
                                detail(null, "语音转写", "条", "Q1", "R1", "1.50"))))))));
        assertThat(read(dupDetail, "$.code", String.class)).isEqualTo("PRJ-0043");
    }

    private String[] createTwoSharedSources(String csA, String csB) {
        String json = post("/api/project/create", createBody("双来源质检验收" + sfx,
                List.of(csA, csB), List.of(
                        row(null, csA, "语音转写", "条", "10",
                                List.of(stage("质检", List.of(detail(null, "语音转写", "条", null, null, "1.20"))))),
                        row(null, csB, "语音转写", "条", "8",
                                List.of(stage("质检", List.of(detail(null, "语音转写", "条", null, null, "0.90"))))))));
        assertThat(read(json, "$.code", String.class)).as(json).isEqualTo("OK");
        String cp1 = read(json, "$.data.pricingRows[0].customerPricingId", String.class);
        String cp2 = read(json, "$.data.pricingRows[1].customerPricingId", String.class);
        String d1 = read(json, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        String d2 = read(json, "$.data.pricingRows[1].stages[0].details[0].id", String.class);
        assertThat(cp1).isNotEqualTo(cp2);
        assertThat(d1).isNotEqualTo(d2);
        return new String[]{read(json, "$.data.id", String.class), cp1, cp2, d1, d2};
    }

    private void assertWrongSourceAndIndependentReprice(String code, String csA, String csB,
            String cp1, String cp2, String d1, String d2) {
        String wrong = post("/api/project/update", updateBody(code, "双来源质检验收" + sfx,
                List.of(csA, csB), List.of(
                        row(cp1, csA, "语音转写", "条", "10",
                                List.of(stage("质检", List.of(detail(d2, "语音转写", "条", null, null, "1.20"))))),
                        row(cp2, csB, "语音转写", "条", "8", List.of()))));
        assertThat(read(wrong, "$.code", String.class)).isEqualTo("PRJ-0009");
        String upd = post("/api/project/update", updateBody(code, "双来源质检验收" + sfx,
                List.of(csA, csB), List.of(
                        row(cp1, csA, "语音转写", "条", "10",
                                List.of(stage("质检", List.of(detail(d1, "语音转写", "条", null, null, "1.35"))))),
                        row(cp2, csB, "语音转写", "条", "8",
                                List.of(stage("质检", List.of(detail(d2, "语音转写", "条", null, null, "0.90"))))))));
        assertThat(read(upd, "$.code", String.class)).as(upd).isEqualTo("OK");
        assertThat(read(upd, "$.data.pricingRows[0].stages[0].details[0].ap", String.class)).isEqualTo("1.35");
        assertThat(read(upd, "$.data.pricingRows[1].stages[0].details[0].ap", String.class)).isEqualTo("0.9");
    }

    private void seedAndAssertSummaryAttribution(String code, long pid, String csA, String csB,
            String cp1, String cp2, String d1, String d2) {
        insertSecondSup(9702, "双源供应商" + sfx, "双源联系人", "4402****9702");
        assignProjectOwners(pid);
        insertApply(9711, "SA-SPLIT-01", 9702, "双源供应商" + sfx, pid, "2026-12", 5, 1, "镇江嘉创", 3, "120");
        insertSplitLine(9711, d1, cp1, "质检", "100", "1.2", "120");
        insertApply(9712, "SA-SPLIT-02", 9702, "双源供应商" + sfx, pid, "2026-12", 5, 1, "镇江嘉创", 3, "90");
        insertSplitLine(9712, d2, cp2, "质检", "100", "0.9", "90");
        insertApply(9713, "SA-SPLIT-03", 9702, "双源供应商" + sfx, pid, "2026-12", 5, 1, "镇江嘉创", 3, "30");
        insertLineWithStage(9713, "语音转写", "条", "质检", "30", "1", "30", "0", 100);
        String pmBody = getAs(pmCookie(), "/api/settleProjectSummary?project=" + code + "&month=2026-12");
        assertThat(pmBody).doesNotContain("customerEntered", "customerTotal", "customerAmount", "diff", "customerLines");
        Map<String, Object> biz = rowsOf(getAs(bizCookie(), "/api/settleBizSummary?project=" + code + "&month=2026-12"));
        Map<String, Object> pm = rowsOf(pmBody);
        assertThat(biz).containsEntry("supplierTotal", "240.00");
        assertThat(pm).containsEntry("supplierTotal", "240.00");
        List<String> expected = List.of(csA + "|数据采集+标注" + sfx + "|120.00",
                csB + "|质检+验收" + sfx + "|90.00", "|未归类|30.00");
        assertThat((List<Map<String, Object>>) biz.get("groups"))
                .extracting(g -> g.get("customerStageId") + "|" + g.get("customerStageName") + "|" + g.get("supplierAmount"))
                .containsExactlyElementsOf(expected);
        assertThat((List<Map<String, Object>>) pm.get("groups"))
                .extracting(g -> g.get("customerStageId") + "|" + g.get("customerStageName") + "|" + g.get("supplierAmount"))
                .containsExactlyElementsOf(expected);
        jdbc.update("update prj_customer_stage set stages = '[\"数据采集\"]'::jsonb where id = ?::bigint", csA);
        Map<String, Object> after = rowsOf(getAs(bizCookie(), "/api/settleBizSummary?project=" + code + "&month=2026-12"));
        assertThat((List<Map<String, Object>>) after.get("groups"))
                .extracting(g -> g.get("customerStageId") + "|" + g.get("supplierAmount"))
                .containsExactly(csA + "|120.00", csB + "|90.00", "|30.00");
    }

    private void assignProjectOwners(long pid) {
        jdbc.update("update prj_project set biz_owner = ?, biz_owners = ?::jsonb, pm = ?, pms = ?::jsonb where id = ?",
                BIZ_NICK, "[\"" + BIZ_NICK + "\"]", PM_NICK, "[\"" + PM_NICK + "\"]", pid);
    }

    private String customerPool(String bizOwner) {
        String code = "C-OPT-" + sfx;
        jdbc.update("insert into cus_customer (name, code, biz_owners, biz_owner) values (?, ?, ?, ?)",
                "可选拆分客户" + sfx, code, bizOwner, bizOwner);
        return String.valueOf(jdbc.queryForObject("select id from cus_customer where code = ?", Long.class, code));
    }

    private String saveStage(String name, List<String> stages) {
        assertThat(read(post("/api/pricingConfig/customerStageSave", Map.of("name", name, "stages", stages, "sortNo", 1)),
                "$.code", String.class)).isEqualTo("OK");
        return jdbc.queryForObject("select id::text from prj_customer_stage where name = ? and deleted = false",
                String.class, name);
    }

    private Map<String, Object> createBody(String name, List<String> cs, List<Map<String, Object>> rows) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("customer", pool);
        m.put("pms", List.of("沈枭雄"));
        m.put("bizOwners", List.of("林川"));
        m.put("started", "2026-09-01");
        m.put("customerStages", cs);
        m.put("pricingRows", rows);
        return m;
    }

    private Map<String, Object> updateBody(String code, String name, List<String> cs, List<Map<String, Object>> rows) {
        Map<String, Object> m = createBody(name, cs, rows);
        m.put("id", code);
        m.put("pm", "沈枭雄");
        m.put("reason", "可选拆分测试调价");
        return m;
    }

    private static Map<String, Object> row(String id, String cs, String type, String unit, Object ar,
            List<Map<String, Object>> stages) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (id != null) {
            m.put("id", id);
        }
        m.put("customerStage", cs);
        m.put("type", type);
        m.put("unit", unit);
        m.put("ar", ar);
        m.put("est", 100);
        m.put("people", 2);
        m.put("stages", stages);
        return m;
    }

    private static Map<String, Object> stage(String name, List<Map<String, Object>> details) {
        return Map.of("stage", name, "details", details);
    }

    private static Map<String, Object> detail(String id, String type, String unit, String queue,
            String remark, Object ap) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (id != null) {
            m.put("id", id);
        }
        m.put("type", type);
        m.put("unit", unit);
        m.put("queue", queue);
        m.put("remark", remark);
        m.put("ap", ap);
        m.put("doneManual", 0);
        return m;
    }

    private void insertSplitLine(long applyId, String detailId, String cpId, String stage,
            String qty, String price, String amount) {
        Long lineId = jdbc.queryForObject("""
                insert into settle_apply_line (apply_id, combination_row_id, customer_pricing_id,
                    data_type, unit, qty, price, amount, final_amount, bonus, coef)
                values (?, ?::bigint, ?::bigint, '语音转写', '条', ?::numeric, ?::numeric,
                    ?::numeric, ?::numeric, 0, 100) returning id
                """, Long.class, applyId, detailId, cpId, qty, price, amount, amount);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) "
                + "values ('settle_apply_line', ?, ?::jsonb)", lineId, "{\"stage\":\"" + stage + "\"}");
    }

    private String getProject(String code) {
        List<Map<String, Object>> rows = JsonPath.parse(get("/api/projects")).read("$.data.rows");
        Map<String, Object> hit = rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
        return new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(hit).toString();
    }

    private long pidOf(String code) {
        return jdbc.queryForObject("select id from prj_project where code = ?", Long.class, code);
    }

    private static <T> T read(String json, String path, Class<T> type) {
        return JsonPath.parse(json).read(path, type);
    }

    private static List<Map<String, Object>> readList(String json, String path) {
        return JsonPath.parse(json).read(path, List.class);
    }
}
