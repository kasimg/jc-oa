package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.ai.AiConstants;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 项目检索 + 结算申请筛选查询集成测试: 项目名/编号解析、字段脱敏、结算申请按条件筛选、
 * ReadGate 范围裁剪与商务退回只读提示。
 */
@SuppressWarnings("unchecked")
class AiSettleQueryTest extends BizReturnTestSupport {

    private static final String RESOLVE = "/api/ai/v1/projects/resolve";
    private static final String APPLIES = "/api/ai/v1/settle/applies";

    private String biz;
    private String apiKey;

    @BeforeEach
    void seed() {
        cleanTables("ai_idempotency_key", "ai_audit_log", "ai_api_key");
        insertBizSup(9101, "查询供应商甲", "张三");
        insertProject(9101, "PRJ-AIQ", "查询测试项目", "管理员", OWNER);
        insertProject(9102, "PRJ-AIQ2", "别的项目", "管理员", "链测·aiq_pm");
        biz = roleSession("aiq_biz", "business", "[\"act:settle.reject\",\"act:project.tab.biz\"]");
        apiKey = createKey(biz, "结算查询");
    }

    private static final String OWNER = "链测·aiq_biz";

    @Test
    void resolveProjectByKeywordAndOnlyMyBiz() {
        String body = post(resolveBody("查询测试项目", null, false));
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("SUCCESS");
        List<Map<String, Object>> items = JsonPath.read(body, "$.data.items");
        assertThat(items).hasSize(1);
        assertThat(items.get(0)).containsEntry("projectCode", "PRJ-AIQ")
                .containsEntry("name", "查询测试项目")
                .containsEntry("state", "执行中");
        assertThat((List<String>) items.get(0).get("bizOwners")).containsExactly(OWNER);
        String mine = post(resolveBody(null, null, true));
        List<Map<String, Object>> mineItems = JsonPath.read(mine, "$.data.items");
        assertThat(mineItems).extracting(m -> m.get("projectCode")).containsExactly("PRJ-AIQ");
        Map<String, Object> audit = jdbc.queryForMap("select operation, result_status, result_code, "
                + "biz_codes::text as biz_codes from ai_audit_log order by id desc limit 1");
        assertThat(audit).containsEntry("operation", "projects.resolve")
                .containsEntry("result_status", "SUCCESS").containsEntry("result_code", "OK");
    }

    @Test
    void searchAppliesFiltersAndReturnsSnapshotHints() {
        insertApply(9301, "SA-2612-Q01", 9101, "查询供应商甲", 9101, "2026-12", 2, 1, "镇江嘉创", 3, "400");
        insertApply(9302, "SA-2612-Q02", 9101, "查询供应商甲", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "500");
        insertApply(9303, "SA-2612-Q03", 9101, "查询供应商甲", 9102, "2026-12", 1, 1, "镇江嘉创", 3, "600");
        String body = getJson(apiKey, APPLIES + "?project=PRJ-AIQ&period=2026-12&supplier=9101"
                + "&status=2,5&onlyMyBiz=false");
        assertThat(code(body)).isEqualTo("OK");
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("SUCCESS");
        List<Map<String, Object>> rows = JsonPath.read(body, "$.data.rows");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("code", "SA-2612-Q01")
                .containsEntry("projectCode", "PRJ-AIQ").containsEntry("supplierCode", "S-9101")
                .containsEntry("period", "2026-12").containsEntry("amount", "400.00")
                .containsEntry("status", 2).containsEntry("statusText", "待供应商确认")
                .containsEntry("version", 1).containsEntry("bizReturnable", true);
        assertThat(rows.get(0).get("batchCode")).isEqualTo("");
        String settled = getJson(apiKey, APPLIES + "?project=PRJ-AIQ&period=2026-11");
        List<Map<String, Object>> srows = JsonPath.read(settled, "$.data.rows");
        assertThat(srows).hasSize(1).first().satisfies(r -> assertThat(r)
                .containsEntry("bizReturnable", false)
                .containsEntry("bizReturnBlockCode", "SETTLED_FIN_REJECT"));
        Map<String, Object> audit = jdbc.queryForMap("select operation, result_status, biz_codes::text as biz_codes "
                + "from ai_audit_log order by id desc limit 1");
        assertThat(audit).containsEntry("operation", "settle.applies")
                .containsEntry("result_status", "SUCCESS");
        assertThat(audit.get("biz_codes")).asString().contains("SA-2612-Q02");
    }

    @Test
    void readGateNarrowsApplyRowsByRoleScope() {
        insertApply(9311, "SA-2612-Q11", 9101, "查询供应商甲", 9101, "2026-12", 2, 1, "镇江嘉创", 3, "400");
        insertApply(9312, "SA-2612-Q12", 9101, "查询供应商甲", 9101, "2026-12", 2, 1, "镇江嘉创", 3, "400");
        insertApply(9313, "SA-2612-Q13", 9101, "查询供应商甲", 9102, "2026-12", 2, 1, "镇江嘉创", 3, "400");
        jdbc.update("update prj_project set pm = '链测·aiq_pm_row', pms = '[\"链测·aiq_pm_row\"]'::jsonb, "
                + "biz_owners = '[\"链测·aiq_pm_row\"]'::jsonb where id = 9101");
        jdbc.update("update prj_project set pm = '管理员', pms = '[\"管理员\"]'::jsonb where id = 9102");
        String pmSession = roleSession("aiq_pm_row", "pm", "[\"act:project.tab.pm\"]");
        jdbc.update("update sys_role set data_scope = 5 where role_key = 'chain_aiq_pm_row'");
        String pmKey = createKey(pmSession, "PM范围");
        String body = getJson(pmKey, APPLIES);
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.read(body, "$.data.rows");
        assertThat(rows).extracting(r -> r.get("code")).contains("SA-2612-Q11")
                .doesNotContain("SA-2612-Q13");
    }

    private Map<String, Object> resolveBody(String keyword, String code, boolean onlyMyBiz) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("keyword", keyword);
        body.put("code", code);
        body.put("onlyMyBiz", onlyMyBiz);
        return body;
    }

    private String post(Map<String, Object> body) {
        ResponseEntity<String> resp = rest.exchange(RESOLVE, HttpMethod.POST,
                new HttpEntity<>(body, bearer(apiKey)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String getJson(String rawKey, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(bearer(rawKey)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String createKey(String session, String name) {
        String body = postAs(session, "/api/aiKeys/create", Map.of("name", name, "ttlDays", 90));
        assertThat(code(body)).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.key", String.class);
    }

    private static HttpHeaders bearer(String raw) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(AiConstants.HEADER_AUTHORIZATION, AiConstants.BEARER_PREFIX + raw);
        return headers;
    }
}
