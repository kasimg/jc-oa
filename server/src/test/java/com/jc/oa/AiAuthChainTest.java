package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.dto.AiKeyCreatedView;
import com.jc.oa.ai.entity.AiApiKeyEntity;
import com.jc.oa.ai.security.AiBearerFilter;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.SecurityFilterChain;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 接入鉴权链集成测试 (计划档 §3.1 #1–#12): Bearer 认人四条件 + 改密拦截 + 单向凭证
 * (AI 口不认会话/会话口不认 Bearer) + 既有会话链照旧; 密钥一律经服务层创建。
 */
@Tag("data-safety")
class AiAuthChainTest extends AiTestSupport {

    @Autowired
    private ApplicationContext applicationContext;

    @BeforeEach
    void cleanKeys() {
        cleanTables("ai_api_key");
    }

    @Test
    void missingAuthorizationReturns401Ai0001() {
        ResponseEntity<String> resp = me(new HttpHeaders());
        assertUnauthorized(resp);
        assertThat(resp.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();
    }

    @Test
    void malformedUnknownOrBasicReturns401Ai0001() {
        String[] values = {
                AiConstants.BEARER_PREFIX + "abc",
                AiConstants.BEARER_PREFIX + "oak_" + "A".repeat(43),
                "Basic xxx"
        };
        for (String value : values) {
            HttpHeaders headers = new HttpHeaders();
            headers.set(AiConstants.HEADER_AUTHORIZATION, value);
            assertUnauthorized(me(headers));
        }
    }

    @Test
    void validKeyReturnsMeWithTraceId() {
        Long uid = resetUser("ai_me_ok", "AI员工");
        AiKeyCreatedView created = createKey(uid, "我的助手");
        ResponseEntity<String> resp = me(bearerHeader(created.key()));
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = resp.getBody();
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(code(body)).isEqualTo("OK");
        assertThat(String.valueOf((Object) JsonPath.read(body, "$.data.userId")))
                .isEqualTo(String.valueOf(uid));
        assertThat((String) JsonPath.read(body, "$.data.username")).isEqualTo("ai_me_ok");
        assertThat((String) JsonPath.read(body, "$.data.nickname")).isEqualTo("AI员工");
        assertThat((String) JsonPath.read(body, "$.data.serverTime"))
                .matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        assertThat(String.valueOf((Object) JsonPath.read(body, "$.data.key.id")))
                .isEqualTo(String.valueOf(created.id()));
        assertThat((String) JsonPath.read(body, "$.traceId")).isNotBlank()
                .isEqualTo(resp.getHeaders().getFirst("X-Trace-Id"));
    }

    @Test
    void expiredKeyReturns401Ai0001() {
        Long uid = resetUser("ai_expired", "过期账号");
        AiKeyCreatedView created = createKey(uid, "已过期");
        jdbc.update("update ai_api_key set expires_at = now() - interval '1 minute' where id = ?",
                created.id());
        assertUnauthorized(me(bearerHeader(created.key())));
    }

    @Test
    void revokedKeyReturns401Ai0001() {
        Long uid = resetUser("ai_revoked", "撤销账号");
        AiKeyCreatedView created = createKey(uid, "已撤销");
        aiKeyWriteService.revoke(uid, created.id());
        assertUnauthorized(me(bearerHeader(created.key())));
    }

    @Test
    void unavailableAccountsReturn401Ai0001() {
        assertUnavailable("ai_disabled", "update sys_user set status = 1 where id = ?");
        assertUnavailable("ai_deleted", "update sys_user set deleted = true where id = ?");
        assertUnavailable("ai_supplier", "update sys_user set user_type = 1 where id = ?");
    }

    @Test
    void mustChangePasswordReturns403Ai0002() {
        Long uid = resetUser("ai_must_pwd", "须改密账号");
        AiKeyCreatedView created = createKey(uid, "待改密");
        jdbc.update("update sys_user set must_change_password = true where id = ?", uid);
        ResponseEntity<String> resp = me(bearerHeader(created.key()));
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        assertThat((String) JsonPath.read(resp.getBody(), "$.status")).isEqualTo("FORBIDDEN");
        assertThat(code(resp.getBody())).isEqualTo("AI-0002");
    }

    @Test
    void validCallRefreshesLastUsedAt() {
        Long uid = resetUser("ai_touch", "刷新账号");
        AiKeyCreatedView created = createKey(uid, "刷新使用");
        assertThat(aiApiKeyMapper.selectById(created.id()).getLastUsedAt()).isNull();
        LocalDateTime before = OaTime.now().minusSeconds(1);
        ResponseEntity<String> resp = me(bearerHeader(created.key()));
        LocalDateTime after = OaTime.now().plusSeconds(1);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        AiApiKeyEntity row = aiApiKeyMapper.selectById(created.id());
        assertThat(row.getLastUsedAt()).isNotNull()
                .isAfterOrEqualTo(before).isBeforeOrEqualTo(after);
    }

    @Test
    void bearerCannotAccessOrdinaryApi() {
        Long uid = resetUser("ai_bearer_plain", "普通口径");
        AiKeyCreatedView created = createKey(uid, "普通口");
        ResponseEntity<String> resp = rest.exchange("/api/projects", HttpMethod.GET,
                new HttpEntity<>(bearerHeader(created.key())), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(401);
        assertThat(code(resp.getBody())).isEqualTo("AUTH-401");
    }

    @Test
    void sessionCookieAloneCannotAccessAiApi() {
        resetUser("ai_cookie_only", "仅会话");
        String session = loginSession("ai_cookie_only", USER_PW);
        ResponseEntity<String> resp = rest.exchange("/api/ai/v1/me", HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertUnauthorized(resp);
    }

    @Test
    void cookieAndBearerUsesBearerIdentity() {
        resetUser("ai_session_a", "会话甲");
        String session = loginSession("ai_session_a", USER_PW);
        Long uidB = resetUser("ai_bearer_b", "密钥乙");
        AiKeyCreatedView created = createKey(uidB, "乙的助手");
        HttpHeaders headers = bearerHeader(created.key());
        headers.add(HttpHeaders.COOKIE, session);
        ResponseEntity<String> resp = me(headers);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat((String) JsonPath.read(resp.getBody(), "$.status")).isEqualTo("SUCCESS");
        assertThat(String.valueOf((Object) JsonPath.read(resp.getBody(), "$.data.userId")))
                .isEqualTo(String.valueOf(uidB));
    }

    @Test
    void aiChainIsEvaluatedBeforeSessionChain() {
        FilterChainProxy proxy = (FilterChainProxy) applicationContext
                .getBean("springSecurityFilterChain");
        List<SecurityFilterChain> chains = proxy.getFilterChains();
        int aiIndex = aiChainIndex(chains);
        assertThat(aiIndex).isNotNegative().isLessThan(chains.size() - 1);
        assertThat(chains.indexOf(firstMatch(chains, "/api/ai/v1/me"))).isEqualTo(aiIndex);
        assertThat(chains.indexOf(firstMatch(chains, "/api/projects"))).isGreaterThan(aiIndex);
    }

    @Test
    void sessionAuthChainStillWorks() {
        String username = "ai_session_chain";
        resetUser(username, "会话链路");
        grantAdminRole(username);
        jdbc.update("update sys_user set must_change_password = true where username = ?", username);
        String session = loginSession(username, USER_PW);
        ResponseEntity<String> meResp = rest.exchange("/api/auth/me", HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(meResp.getStatusCode().value()).isEqualTo(200);
        assertThat(meResp.getBody()).contains(username);
        ResponseEntity<String> blocked = rest.exchange("/api/customers", HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(blocked.getStatusCode().value()).isEqualTo(403);
        assertThat(blocked.getBody()).contains("请先修改初始密码");
        ResponseEntity<String> changed = rest.exchange("/api/auth/password", HttpMethod.POST,
                new HttpEntity<>(Map.of("oldPassword", USER_PW, "newPassword", "Changed123"),
                        cookieHeader(session)), String.class);
        assertThat(changed.getStatusCode().value()).isEqualTo(200);
        assertThat(code(changed.getBody())).isEqualTo("OK");
        ResponseEntity<String> boot = rest.exchange("/api/customers", HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(boot.getStatusCode().value()).isEqualTo(200);
        assertThat(boot.getBody()).contains("\"code\":\"OK\"").contains("rows");
    }

    private static int aiChainIndex(List<SecurityFilterChain> chains) {
        for (int i = 0; i < chains.size(); i++) {
            boolean hasAiFilter = chains.get(i).getFilters().stream()
                    .anyMatch(filter -> filter instanceof AiBearerFilter);
            if (hasAiFilter) {
                return i;
            }
        }
        return -1;
    }

    private static SecurityFilterChain firstMatch(List<SecurityFilterChain> chains, String uri) {
        return chains.stream()
                .filter(chain -> chain.matches(new MockHttpServletRequest("GET", uri)))
                .findFirst()
                .orElseThrow();
    }

    private ResponseEntity<String> me(HttpHeaders headers) {
        return rest.exchange("/api/ai/v1/me", HttpMethod.GET, new HttpEntity<>(headers),
                String.class);
    }

    private void assertUnauthorized(ResponseEntity<String> resp) {
        assertThat(resp.getStatusCode().value()).isEqualTo(401);
        assertThat((String) JsonPath.read(resp.getBody(), "$.status")).isEqualTo("FORBIDDEN");
        assertThat(code(resp.getBody())).isEqualTo("AI-0001");
    }

    private void assertUnavailable(String username, String updateSql) {
        Long uid = resetUser(username, "不可用账号");
        AiKeyCreatedView created = createKey(uid, "不可用");
        jdbc.update(updateSql, uid);
        assertUnauthorized(me(bearerHeader(created.key())));
    }
}
