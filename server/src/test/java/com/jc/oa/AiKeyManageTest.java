package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.ai.AiConstants;
import com.jc.oa.common.base.OaTime;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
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
 * 个人密钥管理三端点集成测试 (计划档 §3.1 #13–#19): 会话链 + OA 信封, 明文仅创建响应一次。
 */
class AiKeyManageTest extends AiTestSupport {

    @BeforeEach
    void cleanKeys() {
        cleanTables("ai_api_key");
    }

    @Test
    void createReturnsRawKeyOnceAndStoresOnlyDigest() throws Exception {
        String user = "ai_key_create";
        resetUser(user, "建钥员工");
        String session = loginSession(user, USER_PW);
        LocalDateTime before = OaTime.now();
        ResponseEntity<String> resp = postAs(session, "/api/aiKeys/create",
                Map.of("name", "我的助手", "ttlDays", 90));
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = resp.getBody();
        assertThat(code(body)).isEqualTo("OK");
        String rawKey = JsonPath.read(body, "$.data.key");
        assertThat(rawKey).matches(AiConstants.RAW_KEY_SHAPE);
        LocalDateTime expiresAt = LocalDateTime.parse(
                JsonPath.read(body, "$.data.expiresAt"), OaTime.DATE_TIME);
        assertThat(expiresAt).isAfterOrEqualTo(before.plusDays(90).minusSeconds(5))
                .isBeforeOrEqualTo(OaTime.now().plusDays(90).plusSeconds(5));
        long id = Long.parseLong(String.valueOf((Object) JsonPath.read(body, "$.data.id")));
        String digest = jdbc.queryForObject("select key_digest from ai_api_key where id = ?",
                String.class, id);
        assertThat(digest).isEqualTo(sha256Hex(rawKey));
        Map<String, Object> row = jdbc.queryForMap(
                "select user_id, name, key_digest from ai_api_key where id = ?", id);
        assertThat(row.values()).doesNotContain(rawKey);
        assertThat(JsonPath.<String>read(body, "$.data.name")).isEqualTo("我的助手");
    }

    @Test
    void createRejectsBadTtlAndBadName() {
        String user = "ai_key_bad_input";
        resetUser(user, "校验员工");
        String session = loginSession(user, USER_PW);
        assertThat(callCreate(session, Map.of("name", "我的助手", "ttlDays", 60)))
                .isEqualTo("AI-0005");
        assertThat(callCreate(session, Map.of("name", "   ", "ttlDays", 90)))
                .isEqualTo("COMMON-0001");
        assertThat(callCreate(session, Map.of("name", "k".repeat(51), "ttlDays", 90)))
                .isEqualTo("COMMON-0001");
    }

    @Test
    void listShowsOnlyOwnKeysNewestFirstWithoutSecret() {
        String userA = "ai_key_list_a";
        String userB = "ai_key_list_b";
        Long uidA = resetUser(userA, "列表甲");
        resetUser(userB, "列表乙");
        String sessionA = loginSession(userA, USER_PW);
        String sessionB = loginSession(userB, USER_PW);
        createKey(uidA, "第一把");
        createKey(uidA, "第二把");
        createKey(resetUser("ai_key_list_c", "列表丙"), "丙的钥匙");

        ResponseEntity<String> resp = getAs(sessionA, "/api/aiKeys");
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = resp.getBody();
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> keys = JsonPath.read(body, "$.data.keys");
        assertThat(keys).hasSize(2);
        assertThat(keys.get(0).get("name")).isEqualTo("第二把");
        assertThat(keys.get(1).get("name")).isEqualTo("第一把");
        for (Map<String, Object> row : keys) {
            assertThat(row).doesNotContainKeys("key", "keyDigest");
        }
        assertThat(body).doesNotContain("keyDigest").doesNotContain("oak_");

        ResponseEntity<String> respB = getAs(sessionB, "/api/aiKeys");
        assertThat((List<?>) JsonPath.read(respB.getBody(), "$.data.keys")).isEmpty();
    }

    @Test
    void revokeOthersKeyRejectedAndTargetStillWorks() {
        String userA = "ai_key_owner";
        String userB = "ai_key_other";
        Long uidA = resetUser(userA, "密钥甲");
        resetUser(userB, "密钥乙");
        String sessionB = loginSession(userB, USER_PW);
        var created = createKey(uidA, "甲的助手");

        ResponseEntity<String> resp = postAs(sessionB, "/api/aiKeys/revoke",
                Map.of("id", created.id()));
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(code(resp.getBody())).isEqualTo("AI-0006");

        ResponseEntity<String> me = rest.exchange("/api/ai/v1/me", HttpMethod.GET,
                new HttpEntity<>(bearerHeader(created.key())), String.class);
        assertThat(me.getStatusCode().value()).isEqualTo(200);
        assertThat(code(me.getBody())).isEqualTo("OK");
    }

    @Test
    void revokeOwnKeyKillsBearerAndIsIdempotent() {
        String user = "ai_key_revoke";
        resetUser(user, "撤销员工");
        String session = loginSession(user, USER_PW);
        ResponseEntity<String> createdResp = postAs(session, "/api/aiKeys/create",
                Map.of("name", "待撤销", "ttlDays", 30));
        String rawKey = JsonPath.read(createdResp.getBody(), "$.data.key");
        long id = Long.parseLong(String.valueOf(
                (Object) JsonPath.read(createdResp.getBody(), "$.data.id")));

        ResponseEntity<String> first = postAs(session, "/api/aiKeys/revoke", Map.of("id", id));
        assertThat(first.getStatusCode().value()).isEqualTo(200);
        assertThat(code(first.getBody())).isEqualTo("OK");

        ResponseEntity<String> me = rest.exchange("/api/ai/v1/me", HttpMethod.GET,
                new HttpEntity<>(bearerHeader(rawKey)), String.class);
        assertThat(me.getStatusCode().value()).isEqualTo(401);
        assertThat((String) JsonPath.read(me.getBody(), "$.status")).isEqualTo("FORBIDDEN");
        assertThat(code(me.getBody())).isEqualTo("AI-0001");

        ResponseEntity<String> again = postAs(session, "/api/aiKeys/revoke", Map.of("id", id));
        assertThat(again.getStatusCode().value()).isEqualTo(200);
        assertThat(code(again.getBody())).isEqualTo("OK");
    }

    @Test
    void supplierSessionCannotCreateKey() {
        String user = "ai_key_supplier";
        resetUser(user, "供应商会话");
        jdbc.update("update sys_user set user_type = 1 where username = ?", user);
        String session = loginSession(user, USER_PW);
        ResponseEntity<String> resp = postAs(session, "/api/aiKeys/create",
                Map.of("name", "供应商钥", "ttlDays", 90));
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(code(resp.getBody())).isEqualTo("AI-0007");
    }

    @Test
    void anonymousListReturns401Auth401() {
        ResponseEntity<String> resp = rest.exchange("/api/aiKeys", HttpMethod.GET,
                new HttpEntity<>(new HttpHeaders()), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(401);
        assertThat(code(resp.getBody())).isEqualTo("AUTH-401");
    }

    private String callCreate(String session, Map<String, Object> body) {
        ResponseEntity<String> resp = postAs(session, "/api/aiKeys/create", body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return code(resp.getBody());
    }

    private ResponseEntity<String> postAs(String session, String path, Object body) {
        return rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
    }

    private ResponseEntity<String> getAs(String session, String path) {
        return rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
    }

    private static String sha256Hex(String raw) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(raw.getBytes(StandardCharsets.UTF_8)));
    }
}
