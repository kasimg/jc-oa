package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.ai.dto.AiDemandRequest;
import com.jc.oa.ai.util.AiKeyUtils;
import com.jc.oa.common.base.handler.OaJsonb;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/**
 * AI 需求提交幂等集成测试: 同键同体重放原单号且只提交/通知一次并记重放审计 /
 * 同键异体拒绝覆盖 / 缺键与超长键拒 / 用户隔离 / 处理中占位可重试。
 */
class AiDemandIdempotencyTest extends DemandAiTestSupport {

    @Test
    @DisplayName("同员工同键同体重放: 返回原响应与原单号, 只落一张单/一次通知, 重放另记审计")
    void replaySameKeySameContentReturnsOriginalOnceAndAuditsReplay() {
        configureDefaultHandler(defaultAdminId());
        AiKey key = createAiKey(subCookie, "幂等重放");
        Map<String, Object> body = aiDemandBody("AI幂等重放需求");
        ResponseEntity<String> first = aiSubmit(key.raw(), "idem-1", body);
        ResponseEntity<String> second = aiSubmit(key.raw(), "idem-1", body);
        assertThat(first.getStatusCode().value()).isEqualTo(200);
        assertThat(second.getStatusCode().value()).isEqualTo(200);
        String out = first.getBody();
        assertThat(second.getBody()).isEqualTo(out);
        String demandCode = dataValue(out, "code");
        assertThat(dataValue(second.getBody(), "code")).isEqualTo(demandCode);
        assertThat(demandCount()).isEqualTo(1);
        assertThat(demandSubmitMessageCount(defaultAdminId())).isEqualTo(1);
        assertThat(aiAuditCount()).isEqualTo(2);
        List<Map<String, Object>> submits = auditsOf("demands.submit");
        assertThat(submits).hasSize(1);
        List<Map<String, Object>> replays = auditsOf("demands.submit.replay");
        assertThat(replays).hasSize(1);
        Map<String, Object> replay = replays.get(0);
        assertThat(replay).containsEntry("user_id", subId).containsEntry("key_id", key.id())
                .containsEntry("result_status", "SUCCESS").containsEntry("result_code", "OK");
        assertThat(JsonPath.parse((String) replay.get("biz_codes")).read("$", List.class))
                .containsExactly(demandCode);
    }

    @Test
    @DisplayName("同键改内容拒绝覆盖 AI-0012: 原单与快照保持不变, 不新增单/通知")
    void sameKeyDifferentContentRejectedAndOriginalKept() {
        configureDefaultHandler(defaultAdminId());
        AiKey key = createAiKey(subCookie, "幂等冲突");
        String bodyA = aiSubmit(key.raw(), "idem-2", aiDemandBody("原始标题")).getBody();
        assertThat(code(bodyA)).isEqualTo("OK");
        String snapshot = jdbc.queryForObject("select response_json from ai_idempotency_key "
                + "where user_id = ? and idem_key = ?", String.class, subId, "idem-2");
        ResponseEntity<String> conflict = aiSubmit(key.raw(), "idem-2", aiDemandBody("篡改标题"));
        assertThat(conflict.getStatusCode().value()).isEqualTo(200);
        String out = conflict.getBody();
        assertThat(JsonPath.<String>read(out, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(code(out)).isEqualTo("AI-0012");
        assertThat(JsonPath.<Object>read(out, "$.data")).isNull();
        assertThat(demandCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select title from demand_main", String.class))
                .isEqualTo("原始标题");
        assertThat(demandSubmitMessageCount(defaultAdminId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select response_json from ai_idempotency_key "
                + "where user_id = ? and idem_key = ?", String.class, subId, "idem-2"))
                .isEqualTo(snapshot);
        assertThat(lastAudit()).containsEntry("operation", "demands.submit")
                .containsEntry("result_status", "NEEDS_INPUT")
                .containsEntry("result_code", "AI-0012");
    }

    @Test
    @DisplayName("缺键/空白键/超长键提交 → AI-0003, 不落单不占幂等行, 每次尝试留审计")
    void missingBlankOrTooLongKeyRejected() {
        configureDefaultHandler(defaultAdminId());
        AiKey key = createAiKey(subCookie, "幂等缺键");
        Map<String, Object> body = aiDemandBody("幂等缺键需求");
        for (String bad : new String[]{null, "   ", "k".repeat(101)}) {
            ResponseEntity<String> resp = aiSubmit(key.raw(), bad, body);
            assertThat(resp.getStatusCode().value()).isEqualTo(200);
            assertThat(JsonPath.<String>read(resp.getBody(), "$.status")).isEqualTo("NEEDS_INPUT");
            assertThat(code(resp.getBody())).isEqualTo("AI-0003");
            assertThat(JsonPath.<Object>read(resp.getBody(), "$.data")).isNull();
        }
        assertThat(demandCount()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from ai_idempotency_key", Long.class))
                .isZero();
        assertThat(auditsOf("demands.submit")).hasSize(3)
                .allSatisfy(row -> assertThat(row).containsEntry("user_id", subId)
                        .containsEntry("result_status", "NEEDS_INPUT")
                        .containsEntry("result_code", "AI-0003"));
    }

    @Test
    @DisplayName("同重试标识按员工隔离: 不同员工同键各自成功并各自通知")
    void sameKeyIsolatedByEmployee() {
        configureDefaultHandler(defaultAdminId());
        AiKey subKey = createAiKey(subCookie, "幂等员工甲");
        AiKey handlerKey = createAiKey(handlerCookie, "幂等员工乙");
        String first = aiSubmit(subKey.raw(), "idem-shared", aiDemandBody("甲的需求")).getBody();
        String second = aiSubmit(handlerKey.raw(), "idem-shared", aiDemandBody("乙的需求")).getBody();
        assertThat(code(first)).isEqualTo("OK");
        assertThat(code(second)).isEqualTo("OK");
        assertThat(dataValue(first, "code")).isNotEqualTo(dataValue(second, "code"));
        assertThat(demandCount()).isEqualTo(2);
        assertThat(demandSubmitMessageCount(defaultAdminId())).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from ai_idempotency_key where idem_key = ?",
                Long.class, "idem-shared")).isEqualTo(2L);
    }

    @Test
    @DisplayName("同键占位未完成 → 200 FAILED AI-0013 retryable, 不落单")
    void inProgressPlaceholderReturnsRetryableAi0013() {
        configureDefaultHandler(defaultAdminId());
        AiKey key = createAiKey(subCookie, "幂等处理中");
        Map<String, Object> body = aiDemandBody("幂等处理中需求");
        AiDemandRequest req = OaJsonb.mapper().convertValue(body, AiDemandRequest.class);
        jdbc.update("insert into ai_idempotency_key (user_id, idem_key, request_hash) "
                + "values (?, ?, ?)", subId, "idem-inprogress", AiKeyUtils.digest(OaJsonb.write(req)));
        ResponseEntity<String> resp = aiSubmit(key.raw(), "idem-inprogress", body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String out = resp.getBody();
        assertThat(JsonPath.<String>read(out, "$.status")).isEqualTo("FAILED");
        assertThat(code(out)).isEqualTo("AI-0013");
        assertThat(JsonPath.<Boolean>read(out, "$.retryable")).isTrue();
        assertThat(demandCount()).isZero();
        assertThat(lastAudit()).containsEntry("operation", "demands.submit")
                .containsEntry("result_status", "FAILED")
                .containsEntry("result_code", "AI-0013");
    }
}
