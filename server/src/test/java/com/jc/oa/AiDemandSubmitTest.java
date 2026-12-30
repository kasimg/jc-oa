package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/**
 * AI 需求正式提交集成测试: 默认受理人/指定受理人路由 + 提交人为实际员工 + 通知受理人 +
 * 实时授权重校验 (密钥撤销/点被收回/默认受理人停用) + 可纠正提示 + 审计留痕。
 */
class AiDemandSubmitTest extends DemandAiTestSupport {

    @Test
    @DisplayName("未指定受理人走默认管理员: 提交人实际员工, 通知默认管理员, 审计落员工与单号")
    void submitRoutesToDefaultAdminCreatesEmployeeDemandAndNotifies() {
        configureDefaultHandler(defaultAdminId());
        AiKey key = createAiKey(subCookie, "提交默认受理人");
        ResponseEntity<String> resp = aiSubmit(key.raw(), "s-default", aiDemandBody("AI默认路由需求"));
        String body = resp.getBody();
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(code(body)).isEqualTo("OK");
        long id = idOf(body);
        String demandCode = dataValue(body, "code");
        assertThat(demandCode).matches("XQ-\\d{8}-\\d{3}");
        assertThat(dataValue(body, "submitterUserId")).isEqualTo(String.valueOf(subId));
        assertThat(dataValue(body, "handlerUserId")).isEqualTo(String.valueOf(defaultAdminId()));
        assertThat(dataValue(body, "handlerName")).isEqualTo(DEF_ADMIN_NAME);
        assertThat(dataValue(body, "status")).isEqualTo("0");
        assertThat(dataValue(body, "statusText")).isEqualTo("待受理");
        assertCreatedRow(id, defaultAdminId(), DEF_ADMIN_NAME);
        assertDefaultNotification(id, demandCode, "AI默认路由需求");
        assertSubmitAudit(key.id(), demandCode);
        assertThat(jdbc.queryForObject("select response_json from ai_idempotency_key "
                + "where user_id = ? and idem_key = ?", String.class, subId, "s-default"))
                .isEqualTo(body);
    }

    @Test
    @DisplayName("明确指定有效受理人时按其选择通知该人, 不通知默认管理员")
    void submitExplicitValidHandlerRoutesToHandler() {
        configureDefaultHandler(defaultAdminId());
        AiKey key = createAiKey(subCookie, "提交指定受理人");
        Map<String, Object> body = withHandler(aiDemandBody("AI指定受理人"), handlerId);
        ResponseEntity<String> resp = aiSubmit(key.raw(), "s-explicit", body);
        String out = resp.getBody();
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(code(out)).isEqualTo("OK");
        assertThat(dataValue(out, "handlerUserId")).isEqualTo(String.valueOf(handlerId));
        assertThat(dataValue(out, "handlerName")).isEqualTo(HAND_NAME);
        assertCreatedRow(idOf(out), handlerId, HAND_NAME);
        assertThat(demandSubmitMessageCount(handlerId)).isEqualTo(1);
        assertThat(demandSubmitMessageCount(defaultAdminId())).isZero();
    }

    @Test
    @DisplayName("预检成功后密钥被撤销: 正式提交 401 AI-0001, 不落单不通知")
    void submitFailsWhenKeyRevokedBetweenPreviewAndSubmit() {
        configureDefaultHandler(defaultAdminId());
        AiKey key = createAiKey(subCookie, "提交撤销密钥");
        Map<String, Object> body = aiDemandBody("密钥撤销需求");
        assertThat(code(aiPreview(key.raw(), body).getBody())).isEqualTo("OK");
        revokeAiKey(subCookie, key.id());
        ResponseEntity<String> resp = aiSubmit(key.raw(), "s-revoked", body);
        assertThat(resp.getStatusCode().value()).isEqualTo(401);
        assertThat(code(resp.getBody())).isEqualTo("AI-0001");
        assertThat(demandCount()).isZero();
        assertThat(demandSubmitMessageCount()).isZero();
    }

    @Test
    @DisplayName("预检成功后员工 demand.use 授权被收回: 正式提交 403 AI-0008 且审计越权, 不落单")
    void submitFailsWhenDemandUseRevokedBetweenPreviewAndSubmit() {
        configureDefaultHandler(defaultAdminId());
        AiKey key = createAiKey(subCookie, "提交收回权限");
        Map<String, Object> body = aiDemandBody("权限收回需求");
        assertThat(code(aiPreview(key.raw(), body).getBody())).isEqualTo("OK");
        removeOpsDemandUse();
        ResponseEntity<String> resp = aiSubmit(key.raw(), "s-forbidden", body);
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        assertThat(code(resp.getBody())).isEqualTo("AI-0008");
        assertThat(demandCount()).isZero();
        assertThat(demandSubmitMessageCount()).isZero();
        Map<String, Object> audit = lastAudit();
        assertThat(audit).containsEntry("user_id", subId).containsEntry("key_id", key.id())
                .containsEntry("operation", "demands.submit")
                .containsEntry("result_status", "FORBIDDEN")
                .containsEntry("result_code", "AI-0008");
    }

    @Test
    @DisplayName("预检成功后默认受理人被停用: 正式提交返回明确可纠正提示, 不落单不通知")
    void submitAfterDefaultDisabledReturnsClearPrompt() {
        configureDefaultHandler(defaultAdminId());
        AiKey key = createAiKey(subCookie, "提交默认停用");
        Map<String, Object> body = aiDemandBody("默认停用需求");
        assertThat(code(aiPreview(key.raw(), body).getBody())).isEqualTo("OK");
        disableDefaultAdmin();
        ResponseEntity<String> resp = aiSubmit(key.raw(), "s-disabled", body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String out = resp.getBody();
        assertThat(JsonPath.<String>read(out, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(code(out)).isEqualTo("AI-0016");
        assertThat(JsonPath.<Boolean>read(out, "$.data.submittable")).isFalse();
        assertThat(issueOf(out, "handlerId", "HANDLER_BAD").get("message"))
                .asString().contains("默认受理人");
        assertThat(demandCount()).isZero();
        assertThat(demandSubmitMessageCount()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from ai_idempotency_key", Long.class))
                .isZero();
        assertThat(lastAudit()).containsEntry("operation", "demands.submit")
                .containsEntry("result_status", "NEEDS_INPUT")
                .containsEntry("result_code", "AI-0016");
    }

    @Test
    @DisplayName("未配置默认受理人提交返回明确提示; 配置后同重试标识重试可成功 (失败不占键)")
    void submitWithoutHandlerReturnsPromptAndAllowsRetryAfterConfig() {
        AiKey key = createAiKey(subCookie, "提交无默认");
        Map<String, Object> body = aiDemandBody("无默认需求");
        ResponseEntity<String> first = aiSubmit(key.raw(), "s-nohandler", body);
        String out = first.getBody();
        assertThat(first.getStatusCode().value()).isEqualTo(200);
        assertThat(code(out)).isEqualTo("AI-0016");
        assertThat(issueOf(out, "handlerId", "HANDLER_REQUIRED").get("message"))
                .asString().contains("默认受理人");
        assertThat(JsonPath.<String>read(out, "$.message")).contains("默认受理人");
        assertThat(demandCount()).isZero();
        assertThat(demandSubmitMessageCount()).isZero();
        assertThat(lastAudit()).containsEntry("operation", "demands.submit")
                .containsEntry("result_status", "NEEDS_INPUT")
                .containsEntry("result_code", "AI-0016");

        configureDefaultHandler(defaultAdminId());
        ResponseEntity<String> retry = aiSubmit(key.raw(), "s-nohandler", body);
        assertThat(retry.getStatusCode().value()).isEqualTo(200);
        assertThat(code(retry.getBody())).isEqualTo("OK");
        assertThat(demandCount()).isEqualTo(1);
        assertThat(demandSubmitMessageCount(defaultAdminId())).isEqualTo(1);
    }

    @Test
    @DisplayName("无 demand.use 点直接提交 → 403 AI-0008 且审计越权, 不落单")
    void submitWithoutDemandUsePointForbiddenAndAudited() {
        Long noneId = userIdOf(NONE_USER);
        AiKey key = createAiKey(noneCookie, "提交无权");
        ResponseEntity<String> resp = aiSubmit(key.raw(), "s-nopoint", aiDemandBody("无权提交"));
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        assertThat(code(resp.getBody())).isEqualTo("AI-0008");
        assertThat(demandCount()).isZero();
        assertThat(demandSubmitMessageCount()).isZero();
        assertThat(lastAudit()).containsEntry("user_id", noneId)
                .containsEntry("key_id", key.id())
                .containsEntry("operation", "demands.submit")
                .containsEntry("result_status", "FORBIDDEN")
                .containsEntry("result_code", "AI-0008");
    }

    private void assertCreatedRow(long id, long handler, String handlerName) {
        Map<String, Object> row = jdbc.queryForMap("select submitter_user_id, submitter_name, "
                + "handler_user_id, handler_name, status, proxy from demand_main where id = ?", id);
        assertThat(((Number) row.get("submitter_user_id")).longValue()).isEqualTo(subId);
        assertThat(row.get("submitter_name")).isEqualTo(SUB_NAME);
        assertThat(((Number) row.get("handler_user_id")).longValue()).isEqualTo(handler);
        assertThat(row.get("handler_name")).isEqualTo(handlerName);
        assertThat(((Number) row.get("status")).intValue()).isZero();
        assertThat(row.get("proxy")).isEqualTo(false);
        Map<String, Object> log = jdbc.queryForMap("select action, operator_user_id, operator_name "
                + "from demand_log where demand_id = ?", id);
        assertThat(log.get("action")).isEqualTo("submit");
        assertThat(((Number) log.get("operator_user_id")).longValue()).isEqualTo(subId);
        assertThat(log.get("operator_name")).isEqualTo(SUB_NAME);
    }

    private void assertDefaultNotification(long id, String demandCode, String title) {
        Map<String, Object> msg = messageOf(defaultAdminId(), "demand_submitted");
        assertThat(String.valueOf(msg.get("content"))).contains(title).contains(demandCode);
        assertThat(msg.get("jump_url")).isEqualTo("/demand/" + id);
        assertThat(demandSubmitMessageCount(defaultAdminId())).isEqualTo(1);
        assertThat(demandSubmitMessageCount(subId)).isZero();
    }

    private void assertSubmitAudit(long keyId, String demandCode) {
        Map<String, Object> audit = lastAudit();
        assertThat(audit).containsEntry("user_id", subId).containsEntry("key_id", keyId)
                .containsEntry("operation", "demands.submit")
                .containsEntry("result_status", "SUCCESS").containsEntry("result_code", "OK");
        assertThat(JsonPath.parse((String) audit.get("biz_codes")).read("$", List.class))
                .containsExactly(demandCode);
    }
}
