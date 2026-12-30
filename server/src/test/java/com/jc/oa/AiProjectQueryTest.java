package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.ai.AiConstants;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * AI 项目核验集成测试 (计划档 §3.1 C C1–C5): 可见单行 + 审计, 不存在/已删/不可见统一折 AI-0011,
 * PM 自见与越权折叠, 无密钥/无效密钥 401 AI-0001。
 */
class AiProjectQueryTest extends AiTestSupport {

    private static final String PROJECT_PATH = "/api/ai/v1/projects/";
    private static final String BATCH_PATH = "/api/ai/v1/projects/batch-create";
    private static final String CUSTOMER_NAME = "核验客户A";
    private static final String PM_NAME = "AIP核验负责人";
    private Long bizUserId;
    private String bizKey;
    private Long pmUserId;
    private String pmKey;
    private String customerId;
    private String cs1;

    @BeforeEach
    void setUp() {
        aiProjectClean();
        aiProjectDictStubs();
        aiProjectGrantBusinessCreate();
        bizUserId = aiProjectUser("aip_biz", "AIP核验商务", "business");
        bizKey = aiProjectKey(bizUserId, "核验测试");
        pmUserId = aiProjectUser("aip_pm", PM_NAME, "pm");
        pmKey = aiProjectKey(pmUserId, "核验PM测试");
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, work_status, hire_date, sys_user_id) "
                + "values ('AIP-PM', ?, 1, 2, current_date - 30, ?)", PM_NAME, pmUserId);
        aiProjectUser("aip_pa", "AIP助理", "pa");
        customerId = aiProjectCustomer("AIP-C1", CUSTOMER_NAME, "商务甲");
        cs1 = aiProjectStage("AIP-阶段一", List.of("AIP-标注"), 1);
    }

    @AfterEach
    void tearDown() {
        aiProjectClean();
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key = 'business')");
    }

    @Test
    void c1VisibleProjectReturnsRowAndAudit() {
        String code = createProject("AIP-核验一");
        String body = aiOkBody(getProject(bizKey, code));
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(code(body)).isEqualTo("OK");
        assertThat(JsonPath.<Boolean>read(body, "$.retryable")).isFalse();
        List<Map<String, Object>> rows = JsonPath.read(body, "$.data.rows");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("id", code).containsEntry("name", "AIP-核验一");
        assertThat(JsonPath.<Map<String, Object>>read(body, "$.data.hiddenColumns")).isNotNull();
        String traceId = JsonPath.read(body, "$.traceId");
        Map<String, Object> audit = jdbc.queryForMap("select user_id, key_id, source, trace_id, "
                + "operation, params::text as params, result_status, result_code, error_reason, "
                + "biz_codes::text as biz_codes from ai_audit_log "
                + "where operation = 'projects.get' order by id desc limit 1");
        Long keyId = jdbc.queryForObject("select id from ai_api_key where user_id = ? "
                + "order by id desc limit 1", Long.class, bizUserId);
        assertThat(audit).containsEntry("user_id", bizUserId).containsEntry("key_id", keyId)
                .containsEntry("source", "AI_HTTP_V1").containsEntry("trace_id", traceId)
                .containsEntry("operation", "projects.get").containsEntry("result_status", "SUCCESS")
                .containsEntry("result_code", "OK");
        assertThat(audit.get("params")).isNotNull();
        assertThat(JsonPath.<String>read((String) audit.get("params"), "$.projectCode"))
                .isEqualTo(code);
        assertThat(JsonPath.<List<String>>read((String) audit.get("biz_codes"), "$"))
                .containsExactly(code);
    }

    @Test
    void c2MissingOrDeletedProjectFoldsNotFound() {
        aiProjectInsertProject("AIP-已删编号", "AIP-已删项目", Long.valueOf(customerId), true, PM_NAME);
        for (String code : List.of("project-19990101-9", "AIP-已删编号")) {
            assertNotFound(getProject(bizKey, code));
            Map<String, Object> audit = jdbc.queryForMap("select operation, result_status, "
                    + "result_code, error_reason, params::text as params, biz_codes::text as biz_codes "
                    + "from ai_audit_log order by id desc limit 1");
            assertThat(audit).containsEntry("operation", "projects.get")
                    .containsEntry("result_status", "NEEDS_INPUT")
                    .containsEntry("result_code", "AI-0011")
                    .containsEntry("error_reason", "项目不存在或不可见");
            assertThat(JsonPath.<String>read((String) audit.get("params"), "$.projectCode"))
                    .isEqualTo(code);
            assertThat(JsonPath.<List<String>>read((String) audit.get("biz_codes"), "$")).isEmpty();
        }
    }

    @Test
    void c3PmWithoutRelationFoldsNotFound() {
        aiProjectInsertProject("AIP-OTHER-1", "AIP-旁人项目", Long.valueOf(customerId), false,
                "AIP旁人");
        ResponseEntity<String> resp = getProject(pmKey, "AIP-OTHER-1");
        assertNotFound(resp);
        assertThat(resp.getBody()).doesNotContain("AIP-旁人项目");
        Map<String, Object> audit = jdbc.queryForMap("select result_status, result_code, "
                + "error_reason, biz_codes::text as biz_codes from ai_audit_log "
                + "order by id desc limit 1");
        assertThat(audit).containsEntry("result_status", "NEEDS_INPUT")
                .containsEntry("result_code", "AI-0011")
                .containsEntry("error_reason", "项目不存在或不可见");
        assertThat(JsonPath.<List<String>>read((String) audit.get("biz_codes"), "$")).isEmpty();
    }

    @Test
    void c4PmInPmsSeesOwnProject() {
        String code = createProject("AIP-PM自见");
        String body = aiOkBody(getProject(pmKey, code));
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.read(body, "$.data.rows");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("id", code);
        Map<String, Object> audit = jdbc.queryForMap("select result_status, result_code, "
                + "biz_codes::text as biz_codes from ai_audit_log "
                + "where operation = 'projects.get' order by id desc limit 1");
        assertThat(audit).containsEntry("result_status", "SUCCESS")
                .containsEntry("result_code", "OK");
        assertThat(JsonPath.<List<String>>read((String) audit.get("biz_codes"), "$"))
                .containsExactly(code);
    }

    @Test
    void c5MissingOrInvalidBearerReturns401() {
        String badKey = "oak_" + "a".repeat(43);
        assertUnauthorized(getProject(null, "smoke-no-such-code"));
        assertUnauthorized(getProject(badKey, "smoke-no-such-code"));
        assertUnauthorized(aiProjectPreview(badKey,
                List.of(aiProjectItem("c5", "AIP-无钥", customerId, PM_NAME, cs1))));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", List.of(aiProjectItem("c5", "AIP-无钥二", customerId, PM_NAME, cs1)));
        ResponseEntity<String> noAuthBatch = rest.exchange(BATCH_PATH, HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
        assertUnauthorized(noAuthBatch);
        assertThat(jdbc.queryForObject("select count(*) from ai_audit_log", Long.class)).isZero();
    }

    private String createProject(String name) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", List.of(aiProjectItem("c", name, customerId, PM_NAME, cs1)));
        HttpHeaders headers = bearerHeader(bizKey);
        headers.set(AiConstants.IDEMPOTENCY_HEADER, "query-create");
        ResponseEntity<String> resp = rest.exchange(BATCH_PATH, HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
        String created = aiOkBody(resp);
        return JsonPath.read(created, "$.data.items[0].projectCode");
    }

    private ResponseEntity<String> getProject(String rawKey, String projectCode) {
        HttpHeaders headers = rawKey == null ? new HttpHeaders() : bearerHeader(rawKey);
        return rest.exchange(PROJECT_PATH + projectCode, HttpMethod.GET,
                new HttpEntity<>(headers), String.class);
    }

    private static void assertNotFound(ResponseEntity<String> resp) {
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = resp.getBody();
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(code(body)).isEqualTo("AI-0011");
        assertThat(JsonPath.<String>read(body, "$.message")).isEqualTo("项目不存在或不可见");
        assertThat(JsonPath.<Boolean>read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Object>read(body, "$.data")).isNull();
    }

    private static void assertUnauthorized(ResponseEntity<String> resp) {
        assertThat(resp.getStatusCode().value()).isEqualTo(401);
        String body = resp.getBody();
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("FORBIDDEN");
        assertThat(code(body)).isEqualTo("AI-0001");
        assertThat(JsonPath.<Object>read(body, "$.data")).isNull();
    }
}
