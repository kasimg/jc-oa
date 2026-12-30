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
}
