package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.ai.AiConstants;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * AI 需求预检/提交/跟踪集成测试夹具: 在 DemandTestSupport 五账号基础上补默认管理员、
 * AI 个人密钥 (经会话自助端点创建)、AI Bearer/REST 原语、配置与审计查询原语。
 */
abstract class DemandAiTestSupport extends DemandTestSupport {

    protected static final String AI_PREVIEW = "/api/ai/v1/demands/preview";
    protected static final String AI_SUBMIT = "/api/ai/v1/demands/submit";
    protected static final String AI_DEMANDS = "/api/ai/v1/demands/";
    protected static final String CONFIG_SAVE = "/api/system/demandDefaultHandlerSave";
    protected static final String CONFIG_KEY = "demand.default_handler_id";
    protected static final String DEF_ADMIN_USER = "demand_defadmin";
    protected static final String DEF_ADMIN_NAME = "需求默认管理员";

    @BeforeEach
    void setUpDemandAiFixtures() {
        cleanTables("ai_idempotency_key", "ai_audit_log", "ai_api_key");
        jdbc.update("delete from sys_config where config_key = ?", CONFIG_KEY);
        ensureUser(DEF_ADMIN_USER, DEF_ADMIN_NAME, PASSWORD);
        grantAdminRole(DEF_ADMIN_USER);
        jdbc.update("update sys_user set status = 0 where username = ?", DEF_ADMIN_USER);
    }

    @AfterEach
    void tearDownDemandAiFixtures() {
        jdbc.update("update sys_user set status = 0 where username = ?", DEF_ADMIN_USER);
        jdbc.update("delete from sys_config where config_key = ?", CONFIG_KEY);
    }

    protected long defaultAdminId() {
        return userIdOf(DEF_ADMIN_USER);
    }

    protected void configureDefaultHandler(long userId) {
        String body = postAs(mgrCookie, CONFIG_SAVE, Map.of("userId", String.valueOf(userId)));
        assertThat(code(body)).isEqualTo("OK");
    }

    protected void disableDefaultAdmin() {
        jdbc.update("update sys_user set status = 1 where username = ?", DEF_ADMIN_USER);
    }

    /** 撤销 OPS 角色的 demand.use 点 (模拟预检后员工授权被收回; 仅保留 handle) */
    protected void removeOpsDemandUse() {
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?",
                Long.class, OPS_ROLE);
        jdbc.update("""
                update sys_field_data
                   set data = jsonb_set(data, '{points}', '["act:demand.handle"]'::jsonb, true)
                 where biz_object = 'sysadmin.role' and biz_id = ?
                """, roleId);
    }

    protected record AiKey(long id, String raw) {
    }

    /** 会话自助建钥: 返回密钥 id 与一次性明文 */
    protected AiKey createAiKey(String session, String name) {
        String body = postAs(session, "/api/aiKeys/create",
                Map.of("name", name, "ttlDays", 90));
        assertThat(code(body)).isEqualTo("OK");
        return new AiKey(JsonPath.parse(body).read("$.data.id", Long.class),
                JsonPath.parse(body).read("$.data.key", String.class));
    }

    protected void revokeAiKey(String session, long keyId) {
        String body = postAs(session, "/api/aiKeys/revoke", Map.of("id", keyId));
        assertThat(code(body)).isEqualTo("OK");
    }

    protected HttpHeaders bearerHeaders(String rawKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(AiConstants.HEADER_AUTHORIZATION, AiConstants.BEARER_PREFIX + rawKey);
        return headers;
    }

    protected ResponseEntity<String> aiPreview(String rawKey, Object body) {
        return rest.exchange(AI_PREVIEW, HttpMethod.POST,
                new HttpEntity<>(body, bearerHeaders(rawKey)), String.class);
    }

    protected ResponseEntity<String> aiSubmit(String rawKey, String idemKey, Object body) {
        HttpHeaders headers = bearerHeaders(rawKey);
        if (idemKey != null) {
            headers.set(AiConstants.IDEMPOTENCY_HEADER, idemKey);
        }
        return rest.exchange(AI_SUBMIT, HttpMethod.POST, new HttpEntity<>(body, headers),
                String.class);
    }

    protected ResponseEntity<String> aiGet(String rawKey, String code) {
        return rest.exchange(AI_DEMANDS + code, HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(rawKey)), String.class);
    }

    protected Map<String, Object> aiDemandBody(String title) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("description", "描述正文");
        body.put("category", "默认");
        body.put("priority", 2);
        body.put("dueDate", "2026-12-31");
        body.put("attachments", List.of());
        return body;
    }

    protected Map<String, Object> withHandler(Map<String, Object> body, long handler) {
        body.put("handlerId", String.valueOf(handler));
        return body;
    }

    @SuppressWarnings("unchecked")
    protected static List<Map<String, Object>> issuesOf(String body) {
        return JsonPath.parse(body).read("$.data.issues", List.class);
    }

    protected static Map<String, Object> issueOf(String body, String field, String code) {
        return issuesOf(body).stream()
                .filter(issue -> field.equals(issue.get("field")) && code.equals(issue.get("code")))
                .findFirst().orElseThrow();
    }

    protected long demandCount() {
        return jdbc.queryForObject("select count(*) from demand_main", Long.class);
    }

    protected long demandSubmitMessageCount() {
        return jdbc.queryForObject("select count(*) from sys_message where msg_type = ?",
                Long.class, "demand_submitted");
    }

    protected long demandSubmitMessageCount(long receiverId) {
        return jdbc.queryForObject("select count(*) from sys_message where msg_type = ? "
                + "and receiver_id = ?", Long.class, "demand_submitted", receiverId);
    }

    protected long aiAuditCount() {
        return jdbc.queryForObject("select count(*) from ai_audit_log", Long.class);
    }

    /** 业务零副作用快照 (不含必留痕的 ai_audit_log): 需求三表 + 需求消息 + 幂等键 */
    protected Map<String, Long> sideEffectCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put("demand_main", demandCount());
        counts.put("demand_log", jdbc.queryForObject("select count(*) from demand_log", Long.class));
        counts.put("demand_comment", jdbc.queryForObject("select count(*) from demand_comment",
                Long.class));
        counts.put("demand_message", jdbc.queryForObject("select count(*) from sys_message "
                + "where msg_type like 'demand_%'", Long.class));
        counts.put("ai_idempotency_key", jdbc.queryForObject(
                "select count(*) from ai_idempotency_key", Long.class));
        return counts;
    }

    protected Map<String, Object> lastAudit() {
        return jdbc.queryForMap("select user_id, key_id, operation, params::text as params, "
                + "result_status, result_code, error_reason, biz_codes::text as biz_codes "
                + "from ai_audit_log order by id desc limit 1");
    }

    protected List<Map<String, Object>> auditsOf(String operation) {
        return jdbc.queryForList("select user_id, key_id, operation, result_status, result_code, "
                + "error_reason, biz_codes::text as biz_codes from ai_audit_log "
                + "where operation = ? order by id", operation);
    }
}
