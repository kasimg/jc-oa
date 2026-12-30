package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 网关 404/405 信封与参数校验文案集成测试 (计划档 §3.1 C1–C6 / D1–D3):
 * 仅 /api/ai/v1 前缀改 AI 信封, /api/aiKeys 保持 OA 信封; 校验文案中文且字段名不重复。
 */
class AiGatewayErrorEnvelopeTest extends AiTestSupport {

    private static final String AI_PREFIX = "/api/ai/v1";
    private static final String PROJECT_CODE = "PMU-AIG-1";
    private String key;

    @BeforeEach
    void setUp() {
        aiProjectClean();
        Long userId = aiProjectUser("aip_env", "AIP信封账号", "business");
        key = aiProjectKey(userId, "信封测试");
        String customerId = aiProjectCustomer("AIP-ENV-C1", "信封客户", "商务甲");
        aiProjectInsertProject(PROJECT_CODE, "AIP-信封项目", Long.valueOf(customerId),
                false, "AIP信封PM");
    }

    @AfterEach
    void tearDown() {
        aiProjectClean();
    }

    @Test
    void c1UnknownAiPathReturns404Ai0014EnvelopeWithHeaderTraceId() {
        ResponseEntity<String> resp = call(HttpMethod.GET, AI_PREFIX + "/no-such-path", null);
        assertAiEnvelope(resp, HttpStatus.NOT_FOUND, "AI-0014", "接口不存在");
    }

    @Test
    void c2WrongMethodOnAiPathReturns405Ai0015() {
        ResponseEntity<String> resp = call(HttpMethod.POST, AI_PREFIX + "/me", null);
        assertAiEnvelope(resp, HttpStatus.METHOD_NOT_ALLOWED, "AI-0015", "请求方法不支持");
    }

    @Test
    void c3GetProjectsPreviewIs405NotPathVariable() {
        ResponseEntity<String> resp = call(HttpMethod.GET, AI_PREFIX + "/projects/preview", null);
        assertAiEnvelope(resp, HttpStatus.METHOD_NOT_ALLOWED, "AI-0015", "请求方法不支持");
    }

    @Test
    void c4RealProjectCodeStillQueried() {
        ResponseEntity<String> resp = call(HttpMethod.GET, AI_PREFIX + "/projects/" + PROJECT_CODE,
                null);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = resp.getBody();
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.read(body, "$.data.rows");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("id", PROJECT_CODE);
    }

    @Test
    void c5UnknownAiPathWithoutBearerStill401Ai0001() {
        HttpHeaders headers = new HttpHeaders();
        ResponseEntity<String> resp = rest.exchange(AI_PREFIX + "/no-such-path",
                HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(401);
        String body = resp.getBody();
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("FORBIDDEN");
        assertThat(code(body)).isEqualTo("AI-0001");
    }

    @Test
    void c6AiKeysMissingPathAndMethodStayOaEnvelope() {
        HttpHeaders headers = cookieHeader(loginSession("aip_env", USER_PW));
        ResponseEntity<String> notFound = rest.exchange("/api/aiKeys/no-such-path",
                HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertThat(notFound.getStatusCode().value()).isEqualTo(404);
        assertOaEnvelope(notFound.getBody(), "COMMON-0002", "资源不存在");
        ResponseEntity<String> badMethod = rest.exchange("/api/aiKeys/create",
                HttpMethod.GET, new HttpEntity<>(headers), String.class);
        assertThat(badMethod.getStatusCode().value()).isEqualTo(405);
        assertOaEnvelope(badMethod.getBody(), "COMMON-0003", "请求方法不支持");
    }

    @Test
    void d1EmptyItemsUsesChineseMessageWithoutDuplicateField() {
        ResponseEntity<String> resp = postJson(AI_PREFIX + "/projects/preview",
                Map.of("items", List.of()));
        assertAi0003Message(resp, "参数校验失败: items 不能为空");
    }

    @Test
    void d2OverlongCustomerNameUsesChineseMessage() {
        ResponseEntity<String> resp = postJson(AI_PREFIX + "/customers/resolve",
                Map.of("items", List.of(Map.of("name", "客".repeat(201)))));
        assertAi0003Message(resp, "参数校验失败: items[0].name 不能超过 200 字");
    }

    @Test
    void d3MalformedJsonUsesChineseFallback() {
        HttpHeaders headers = bearerHeader(key);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> resp = rest.exchange(AI_PREFIX + "/customers/resolve",
                HttpMethod.POST, new HttpEntity<>("{", headers), String.class);
        assertAi0003Message(resp, "参数校验失败: 请求体不是合法 JSON");
    }

    // ---------- 夹具与断言 ----------

    private ResponseEntity<String> call(HttpMethod method, String path, Object body) {
        return rest.exchange(path, method, new HttpEntity<>(body, bearerHeader(key)), String.class);
    }

    private ResponseEntity<String> postJson(String path, Object body) {
        return call(HttpMethod.POST, path, body);
    }

    private void assertAiEnvelope(ResponseEntity<String> resp, HttpStatus status,
            String expectedCode, String expectedMessage) {
        assertThat(resp.getStatusCode().value()).isEqualTo(status.value());
        String body = resp.getBody();
        assertThat(JsonPath.<Map<String, Object>>read(body, "$"))
                .containsOnlyKeys("status", "code", "message", "data", "retryable", "traceId");
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(code(body)).isEqualTo(expectedCode);
        assertThat((String) JsonPath.read(body, "$.message")).isEqualTo(expectedMessage);
        assertThat(JsonPath.<Object>read(body, "$.data")).isNull();
        assertThat((Boolean) JsonPath.read(body, "$.retryable")).isFalse();
        assertThat((String) JsonPath.read(body, "$.traceId")).isNotBlank()
                .isEqualTo(resp.getHeaders().getFirst("X-Trace-Id"));
    }

    private static void assertAi0003Message(ResponseEntity<String> resp, String expectedMessage) {
        aiAssert0003(resp);
        assertThat((String) JsonPath.read(resp.getBody(), "$.message"))
                .isEqualTo(expectedMessage);
    }

    private static void assertOaEnvelope(String body, String expectedCode,
            String expectedMessage) {
        assertThat(JsonPath.<Map<String, Object>>read(body, "$"))
                .containsOnlyKeys("code", "message", "data", "traceId");
        assertThat(code(body)).isEqualTo(expectedCode);
        assertThat((String) JsonPath.read(body, "$.message")).isEqualTo(expectedMessage);
    }
}
