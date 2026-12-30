package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/**
 * AI 需求预检集成测试: 合法预检回退默认管理员 / 缺字段无效分类与失效受理人逐项可纠正 /
 * 标题描述优先级日期附件规则 / 无 demand.use 点 403 越权审计 / 全程零业务副作用 (仅留审计)。
 */
class AiDemandPreviewTest extends DemandAiTestSupport {

    @Test
    @DisplayName("合法预检: 未指定受理人回退默认管理员, 返回待提交内容, 零业务副作用 + 审计落实际员工")
    void validPreviewResolvesDefaultHandlerAndHasNoSideEffect() {
        configureDefaultHandler(defaultAdminId());
        AiKey key = createAiKey(subCookie, "预检合法");
        Map<String, Long> before = sideEffectCounts();
        long auditBefore = aiAuditCount();
        ResponseEntity<String> resp = aiPreview(key.raw(), aiDemandBody("AI预检需求"));
        String body = resp.getBody();
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(code(body)).isEqualTo("OK");
        assertThat(JsonPath.<Boolean>read(body, "$.data.submittable")).isTrue();
        assertThat(JsonPath.<String>read(body, "$.data.title")).isEqualTo("AI预检需求");
        assertThat(JsonPath.<String>read(body, "$.data.category")).isEqualTo("默认");
        assertThat(JsonPath.<Integer>read(body, "$.data.priority")).isEqualTo(2);
        assertThat(JsonPath.<String>read(body, "$.data.priorityText")).isEqualTo("中");
        assertThat(JsonPath.<String>read(body, "$.data.dueDate")).isEqualTo("2026-12-31");
        assertThat(String.valueOf((Object) JsonPath.read(body, "$.data.handlerUserId")))
                .isEqualTo(String.valueOf(defaultAdminId()));
        assertThat(JsonPath.<String>read(body, "$.data.handlerName")).isEqualTo(DEF_ADMIN_NAME);
        assertThat(issuesOf(body)).isEmpty();
        assertThat(sideEffectCounts()).isEqualTo(before);
        assertThat(aiAuditCount()).isEqualTo(auditBefore + 1);
        Map<String, Object> audit = lastAudit();
        assertThat(audit).containsEntry("user_id", subId).containsEntry("key_id", key.id())
                .containsEntry("operation", "demands.preview")
                .containsEntry("result_status", "SUCCESS").containsEntry("result_code", "OK");
        assertThat(JsonPath.parse((String) audit.get("params")).read("$.submittable", Boolean.class))
                .isTrue();
        assertThat(JsonPath.parse((String) audit.get("biz_codes")).read("$", List.class))
                .isEmpty();
    }

    @Test
    @DisplayName("缺字段/无效分类/无效受理人逐项可纠正; 未配置默认受理人提示明确且零业务副作用")
    void invalidPreviewCollectsActionableIssues() {
        AiKey key = createAiKey(subCookie, "预检缺项");
        Map<String, Object> bad = new LinkedHashMap<>();
        bad.put("title", " ");
        bad.put("description", "");
        bad.put("category", "不存在分类");
        bad.put("handlerId", "999999999");
        ResponseEntity<String> resp = aiPreview(key.raw(), bad);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = resp.getBody();
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(code(body)).isEqualTo("AI-0016");
        assertThat(JsonPath.<Boolean>read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Boolean>read(body, "$.data.submittable")).isFalse();
        issueOf(body, "title", "TITLE_REQUIRED");
        issueOf(body, "description", "DESCRIPTION_REQUIRED");
        issueOf(body, "category", "CATEGORY_BAD");
        issueOf(body, "handlerId", "HANDLER_BAD");

        Map<String, Long> before = sideEffectCounts();
        String noDefault = aiPreview(key.raw(), aiDemandBody("缺默认受理人")).getBody();
        assertThat(JsonPath.<String>read(noDefault, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(code(noDefault)).isEqualTo("AI-0016");
        assertThat(issueOf(noDefault, "handlerId", "HANDLER_REQUIRED").get("message"))
                .asString().contains("默认受理人");
        assertThat(JsonPath.<String>read(noDefault, "$.message")).contains("默认受理人");
        assertThat(sideEffectCounts()).isEqualTo(before);
    }

    @Test
    @DisplayName("默认受理人停用后预检可纠正; 明确指定有效受理人时保留该选择")
    void defaultDisabledAndExplicitHandlerOverride() {
        configureDefaultHandler(defaultAdminId());
        disableDefaultAdmin();
        AiKey key = createAiKey(subCookie, "预检受理人");
        String noExplicit = aiPreview(key.raw(), aiDemandBody("默认停用")).getBody();
        assertThat(code(noExplicit)).isEqualTo("AI-0016");
        assertThat(issueOf(noExplicit, "handlerId", "HANDLER_BAD").get("message"))
                .asString().contains("默认受理人");

        String explicit = aiPreview(key.raw(),
                withHandler(aiDemandBody("指定受理人"), handlerId)).getBody();
        assertThat(code(explicit)).isEqualTo("OK");
        assertThat(JsonPath.<Boolean>read(explicit, "$.data.submittable")).isTrue();
        assertThat(String.valueOf((Object) JsonPath.read(explicit, "$.data.handlerUserId")))
                .isEqualTo(String.valueOf(handlerId));
        assertThat(JsonPath.<String>read(explicit, "$.data.handlerName")).isEqualTo(HAND_NAME);
    }

    @Test
    @DisplayName("标题描述超长/优先级/日期/附件规则逐项报错, 零业务副作用")
    void fieldRulesReportIssuesWithoutSideEffects() {
        configureDefaultHandler(defaultAdminId());
        AiKey key = createAiKey(subCookie, "预检字段规则");
        Map<String, Object> body = aiDemandBody("题".repeat(101));
        body.put("description", "描".repeat(2001));
        body.put("priority", 9);
        body.put("dueDate", "2026/01/01");
        body.put("attachments", List.of(Map.of("path", "/a"), Map.of("path", "/b"),
                Map.of("path", "/c"), Map.of("path", "/d"), Map.of("path", "/e"),
                Map.of("path", "/f")));
        String result = aiPreview(key.raw(), body).getBody();
        assertThat(code(result)).isEqualTo("AI-0016");
        issueOf(result, "title", "TITLE_TOO_LONG");
        issueOf(result, "description", "DESCRIPTION_TOO_LONG");
        issueOf(result, "priority", "INVALID_INPUT");
        issueOf(result, "dueDate", "INVALID_INPUT");
        issueOf(result, "attachments", "INVALID_INPUT");
        assertThat(demandCount()).isZero();
        assertThat(demandSubmitMessageCount()).isZero();
    }

    @Test
    @DisplayName("无 demand.use 点预检 → 403 AI-0008 且审计记为越权, 零业务副作用")
    void previewWithoutDemandUsePointForbiddenAndAudited() {
        Long noneId = userIdOf(NONE_USER);
        AiKey key = createAiKey(noneCookie, "预检无权");
        Map<String, Long> before = sideEffectCounts();
        ResponseEntity<String> resp = aiPreview(key.raw(), aiDemandBody("无权预检"));
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        String body = resp.getBody();
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("FORBIDDEN");
        assertThat(code(body)).isEqualTo("AI-0008");
        assertThat(JsonPath.<Object>read(body, "$.data")).isNull();
        assertThat(sideEffectCounts()).isEqualTo(before);
        Map<String, Object> audit = lastAudit();
        assertThat(audit).containsEntry("user_id", noneId).containsEntry("key_id", key.id())
                .containsEntry("operation", "demands.preview")
                .containsEntry("result_status", "FORBIDDEN")
                .containsEntry("result_code", "AI-0008");
    }
}
