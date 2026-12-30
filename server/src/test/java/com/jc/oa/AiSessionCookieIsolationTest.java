package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.ai.dto.AiKeyCreatedView;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 口会话 Cookie 隔离集成测试 (计划档 §3.1 B1–B3):
 * /api/ai/v1/** 在 Spring Session 过滤器前忽略 SESSION Cookie, 响应无 Set-Cookie, 不续期会话;
 * OA 会话链行为不变。
 */
@Tag("data-safety")
class AiSessionCookieIsolationTest extends AiTestSupport {

    private static final long STALE_ACCESS_TIME = System.currentTimeMillis() - 60_000L;

    @BeforeEach
    void cleanKeys() {
        cleanTables("ai_api_key");
    }

    @Test
    void aiCallWithSessionCookieAndBearerDoesNotRenewSession() {
        String sessionUser = "ai_iso_b1_session";
        resetUser(sessionUser, "会话甲");
        String sessionCookie = loginSession(sessionUser, USER_PW);
        String primaryId = pinStaleLastAccess(sessionUser);
        Long bearerUserId = resetUser("ai_iso_b1_bearer", "密钥乙");
        AiKeyCreatedView created = createKey(bearerUserId, "乙的助手");
        HttpHeaders headers = bearerHeader(created.key());
        headers.add(HttpHeaders.COOKIE, sessionCookie);

        ResponseEntity<String> resp = rest.exchange("/api/ai/v1/me", HttpMethod.GET,
                new HttpEntity<>(headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat((String) JsonPath.read(resp.getBody(), "$.status")).isEqualTo("SUCCESS");
        assertThat(String.valueOf((Object) JsonPath.read(resp.getBody(), "$.data.userId")))
                .isEqualTo(String.valueOf(bearerUserId));
        assertThat(lastAccessTime(primaryId)).isEqualTo(STALE_ACCESS_TIME);
        assertThat(resp.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();

        ResponseEntity<String> oaMe = rest.exchange("/api/auth/me", HttpMethod.GET,
                new HttpEntity<>(cookieHeader(sessionCookie)), String.class);
        assertThat(oaMe.getStatusCode().value()).isEqualTo(200);
        assertThat(oaMe.getBody()).contains(sessionUser);
    }

    @Test
    void aiCallWithOnlySessionCookieReturns401WithoutRenewingSession() {
        String user = "ai_iso_b2_cookie";
        resetUser(user, "仅会话");
        String sessionCookie = loginSession(user, USER_PW);
        String primaryId = pinStaleLastAccess(user);

        ResponseEntity<String> resp = rest.exchange("/api/ai/v1/me", HttpMethod.GET,
                new HttpEntity<>(cookieHeader(sessionCookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(401);
        assertThat((String) JsonPath.read(resp.getBody(), "$.status")).isEqualTo("FORBIDDEN");
        assertThat(code(resp.getBody())).isEqualTo("AI-0001");
        assertThat(resp.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();
        assertThat(lastAccessTime(primaryId)).isEqualTo(STALE_ACCESS_TIME);
    }

    @Test
    void oaSessionChainIsUnchanged() {
        String user = "ai_iso_b3_oa";
        resetUser(user, "OA会话");
        String sessionCookie = loginSession(user, USER_PW);
        String primaryId = pinStaleLastAccess(user);

        ResponseEntity<String> resp = rest.exchange("/api/auth/me", HttpMethod.GET,
                new HttpEntity<>(cookieHeader(sessionCookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody()).contains("\"code\":\"OK\"").contains(user);
        assertThat(lastAccessTime(primaryId)).isGreaterThan(STALE_ACCESS_TIME);
    }

    private String pinStaleLastAccess(String username) {
        Map<String, Object> row = jdbc.queryForMap(
                "select primary_id from spring_session where principal_name = ? "
                        + "order by creation_time desc limit 1", username);
        String primaryId = String.valueOf(row.get("primary_id")).trim();
        jdbc.update("update spring_session set last_access_time = ? where primary_id = ?",
                STALE_ACCESS_TIME, primaryId);
        return primaryId;
    }

    private long lastAccessTime(String primaryId) {
        return jdbc.queryForObject(
                "select last_access_time from spring_session where primary_id = ?",
                Long.class, primaryId);
    }
}
