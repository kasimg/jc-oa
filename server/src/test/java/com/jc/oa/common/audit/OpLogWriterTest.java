package com.jc.oa.common.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

/**
 * OpLogWriter 纯函数面单测 (轮6 ②): 掩码/基建参数剔除/截断保合法/单参裸形。
 * 切面接线 (writeAcl 过滤、permit 排除) 依赖容器, 冒烟留给起环境后的真机验证。
 */
class OpLogWriterTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void masksPasswordFamilyRecursively() throws Exception {
        Map<String, Object> body = Map.of(
                "username", "ann",
                "password", "secret",
                "nested", Map.of("newPassword", "x",
                        "list", List.of(Map.of("pwd", "y"))));
        JsonNode node = JSON.readTree(OpLogWriter.paramsJson(new Object[] {body}));
        assertEquals(AuditConstants.MASK_MARKER, node.path("password").asText());
        assertEquals("ann", node.path("username").asText());
        assertEquals(AuditConstants.MASK_MARKER, node.path("nested").path("newPassword").asText());
        assertEquals(AuditConstants.MASK_MARKER,
                node.path("nested").path("list").get(0).path("pwd").asText());
    }

    @Test
    void skipsServletInfraAndRecordsMultipartFilenames() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockMultipartFile file = new MockMultipartFile("f", "结算单.pdf", "application/pdf", new byte[] {1});
        JsonNode node = JSON.readTree(
                OpLogWriter.paramsJson(new Object[] {request, response, file, "ok"}));
        assertEquals("结算单.pdf", node.path("arg2").asText());
        assertEquals("ok", node.path("arg3").asText());
        assertTrue(node.has("arg0"));
    }

    @Test
    void truncatesOversizePayloadButStaysValidJson() throws Exception {
        JsonNode node = JSON.readTree(
                OpLogWriter.paramsJson(new Object[] {Map.of("k", "x".repeat(40000))}));
        assertTrue(node.has(AuditConstants.KEY_TRUNCATED));
        assertTrue(node.path(AuditConstants.KEY_PREVIEW).asText().length()
                <= AuditConstants.PARAMS_MAX_CHARS);
    }

    @Test
    void singleBodyArgStaysBareJson() throws Exception {
        assertEquals("{\"a\":1}", OpLogWriter.paramsJson(new Object[] {Map.of("a", 1)}));
    }

    @Test
    void masksSensitiveQueryStringParameters() {
        String raw = "page=1&password=p1&pwd=p2&token=t1&secret=s1"
                + "&apiKey=k1&api_key=k2&api%5Fkey=secret&accessKey=ak1&access_key=ak2"
                + "&Authorization=Bearer%20abc&phone=13800138000&debug";
        String masked = OpLogWriter.maskQuery(raw);
        assertEquals("page=1&password=***&pwd=***&token=***&secret=***"
                + "&apiKey=***&api_key=***&api%5Fkey=***&accessKey=***&access_key=***"
                + "&Authorization=***&phone=13800138000&debug", masked);
    }

    @Test
    void masksCredentialAndFinancialIdKeysButKeepsPhoneAndNormalFields() throws Exception {
        Map<String, Object> body = Map.ofEntries(
                Map.entry("token", "tok-1"),
                Map.entry("secret", "sec-1"),
                Map.entry("apiKey", "ak-1"),
                Map.entry("api_key", "ak-2"),
                Map.entry("accessKey", "ac-1"),
                Map.entry("access_key", "ac-2"),
                Map.entry("authorization", "Bearer xyz"),
                Map.entry("idCard", "110101199001011234"),
                Map.entry("id_card", "110101199001011235"),
                Map.entry("idNo", "110101199001011236"),
                Map.entry("id_no", "110101199001011237"),
                Map.entry("identityNo", "110101199001011238"),
                Map.entry("bankAccount", "6222021001112223333"),
                Map.entry("bank_account", "6222021001112223334"),
                Map.entry("bankCard", "6222021001112223335"),
                Map.entry("bank_card", "6222021001112223336"),
                Map.entry("cardNo", "6222021001112223337"),
                Map.entry("card_no", "6222021001112223338"),
                Map.entry("accountNo", "6222021001112223339"),
                Map.entry("account_no", "6222021001112223340"),
                Map.entry("phone", "13800138000"),
                Map.entry("mobile", "13900139000"),
                Map.entry("paidNo", "PAY-2026-001"),
                Map.entry("username", "alice"));
        JsonNode node = JSON.readTree(OpLogWriter.paramsJson(new Object[] {body}));
        for (String key : List.of(
                "token", "secret", "apiKey", "api_key", "accessKey", "access_key", "authorization",
                "idCard", "id_card", "idNo", "id_no", "identityNo",
                "bankAccount", "bank_account", "bankCard", "bank_card",
                "cardNo", "card_no", "accountNo", "account_no")) {
            assertEquals(AuditConstants.MASK_MARKER, node.path(key).asText(), "key should be masked: " + key);
        }
        assertEquals("13800138000", node.path("phone").asText());
        assertEquals("13900139000", node.path("mobile").asText());
        assertEquals("PAY-2026-001", node.path("paidNo").asText());
        assertEquals("alice", node.path("username").asText());
    }
}
