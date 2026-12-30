package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户批量匹配集成测试 (计划档 §3.1 A C1–C8): 三字段匹配 / 歧义 / 查无与已删 / 混批 /
 * 403 权限拒 / hr 字段脱敏 / 入参校验。夹具自建自清 (客户 name/code 有 live 唯一索引)。
 */
class AiCustomerResolveTest extends AiTestSupport {

    private static final String PATH = "/api/ai/v1/customers/resolve";

    @BeforeEach
    void cleanAiKeys() {
        cleanTables("ai_api_key");
    }

    @AfterEach
    void removeFixtures() {
        jdbc.update("delete from cus_customer where code like 'AIQ%' "
                + "or code in ('K1', 'EP-CUST-1')");
    }

    @Test
    void c1MatchesNameAndReturnsCandidate() {
        insertCustomer("K1", "嘉创科技", "嘉创");
        String body = resolve(bearer("aiq_c1", "business"),
                List.of(Map.of("sourceRef", "r1", "name", "嘉创科技")));
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(code(body)).isEqualTo("OK");
        assertThat((Boolean) JsonPath.read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Integer>read(body, "$.data.total")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.matched")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.ambiguous")).isZero();
        assertThat(JsonPath.<Integer>read(body, "$.data.notFound")).isZero();
        Map<String, Object> item = itemAt(body, 0);
        assertThat(item).containsEntry("sourceRef", "r1").containsEntry("status", "MATCHED")
                .containsEntry("code", "OK").containsEntry("message", "成功");
        List<Map<String, Object>> candidates = JsonPath.read(body,
                "$.data.items[0].candidates");
        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0)).containsOnlyKeys("id", "code", "name", "short")
                .containsEntry("code", "K1").containsEntry("name", "嘉创科技")
                .containsEntry("short", "嘉创");
        assertThat(String.valueOf(candidates.get(0).get("id"))).isNotBlank();
    }

    @Test
    void c2MatchesShortCodeIgnoringCaseAndSurroundingBlank() {
        insertCustomer("K1", "嘉创科技", "嘉创");
        String body = resolve(bearer("aiq_c2", "business"), List.of(
                Map.of("sourceRef", "s1", "name", " 嘉创 "),
                Map.of("sourceRef", "s2", "name", "k1"),
                Map.of("sourceRef", "s3", "name", " 嘉创科技 ")));
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(JsonPath.<Integer>read(body, "$.data.matched")).isEqualTo(3);
        for (int i = 0; i < 3; i++) {
            Map<String, Object> item = itemAt(body, i);
            assertThat(item).containsEntry("status", "MATCHED").containsEntry("code", "OK");
            assertThat(JsonPath.<List<Map<String, Object>>>read(body,
                    "$.data.items[" + i + "].candidates")).hasSize(1);
        }
    }

    @Test
    void c3SameShortNameGivesAmbiguousNeedsInput() {
        insertCustomer("AIQ-3A", "甲科技", "同名简称");
        insertCustomer("AIQ-3B", "乙科技", "同名简称");
        String body = resolve(bearer("aiq_c3", "business"),
                List.of(Map.of("sourceRef", "r1", "name", "同名简称")));
        assertNeedsInput(body);
        assertThat(JsonPath.<Integer>read(body, "$.data.ambiguous")).isEqualTo(1);
        Map<String, Object> item = itemAt(body, 0);
        assertThat(item).containsEntry("status", "AMBIGUOUS")
                .containsEntry("code", "CUSTOMER_AMBIGUOUS")
                .containsEntry("message", "匹配到多个候选, 请补充区分信息");
        List<Map<String, Object>> candidates = JsonPath.read(body,
                "$.data.items[0].candidates");
        assertThat(candidates).hasSize(2);
        assertThat(Long.parseLong(String.valueOf(candidates.get(0).get("id"))))
                .isLessThan(Long.parseLong(String.valueOf(candidates.get(1).get("id"))));
        assertThat(candidates.get(0).get("code")).isIn("AIQ-3A", "AIQ-3B");
    }

    @Test
    void c4NotFoundAndDeletedCustomerExcluded() {
        insertDeletedCustomer("AIQ-4D", "已删客户");
        String key = bearer("aiq_c4", "business");
        String miss = resolve(key, List.of(Map.of("sourceRef", "r1", "name", "查无此客户")));
        assertNotFound(miss);
        assertThat(JsonPath.<Integer>read(miss, "$.data.notFound")).isEqualTo(1);
        assertNotFound(resolve(key, List.of(Map.of("sourceRef", "r2", "name", "已删客户"))));
    }

    @Test
    void c5MixedBatchKeepsInputOrderAndCounts() {
        insertCustomer("K1", "嘉创科技", "嘉创");
        insertCustomer("AIQ-5A", "混批甲", "混批简称");
        insertCustomer("AIQ-5B", "混批乙", "混批简称");
        String body = resolve(bearer("aiq_c5", "business"), List.of(
                Map.of("sourceRef", "a", "name", "嘉创科技"),
                Map.of("sourceRef", "b", "name", "混批简称"),
                Map.of("sourceRef", "c", "name", "查无此客户")));
        assertNeedsInput(body);
        assertThat(JsonPath.<Integer>read(body, "$.data.total")).isEqualTo(3);
        assertThat(JsonPath.<Integer>read(body, "$.data.matched")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.ambiguous")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.notFound")).isEqualTo(1);
        assertThat(itemAt(body, 0)).containsEntry("sourceRef", "a")
                .containsEntry("status", "MATCHED");
        assertThat(itemAt(body, 1)).containsEntry("sourceRef", "b")
                .containsEntry("status", "AMBIGUOUS");
        assertThat(itemAt(body, 2)).containsEntry("sourceRef", "c")
                .containsEntry("status", "NOT_FOUND");
    }

    @Test
    void c6RolesWithoutCustomerReadGet403Forbidden() {
        insertCustomer("K1", "嘉创科技", "嘉创");
        ResponseEntity<String> pm = post(bearer("aiq_c6_pm", "pm"), List.of(
                Map.of("sourceRef", "r1", "name", "嘉创科技")));
        assertForbidden(pm);
        // 无角色账号 = base employee: customers 在 denyBases 内, 整键不发同样 403
        ResponseEntity<String> noRole = post(bearer("aiq_c6_none", null), List.of(
                Map.of("sourceRef", "r1", "name", "嘉创科技")));
        assertForbidden(noRole);
    }

    @Test
    void c7HrSeesAliasInsteadOfRealName() {
        insertCustomer("AIQ-C7", "AI7端点冒烟客户", "AI7端点简称");
        String body = resolve(bearer("aiq_c7", "hr"),
                List.of(Map.of("sourceRef", "r1", "name", "AI7端点冒烟客户")));
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(itemAt(body, 0)).containsEntry("status", "MATCHED");
        List<Map<String, Object>> candidates = JsonPath.read(body,
                "$.data.items[0].candidates");
        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0)).containsEntry("code", "AIQ-C7")
                .containsEntry("name", "AIQ-C7").containsEntry("short", "AIQ-C7");
        assertThat(body).doesNotContain("AI7端点冒烟客户").doesNotContain("AI7端点简称");
    }

    @Test
    void c8InvalidBatchRejectedWithAi0003() {
        List<Map<String, String>> tooMany = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            tooMany.add(Map.of("name", "批" + i));
        }
        String key = bearer("aiq_c8", "business");
        assertBadRequest(post(key, List.of()));
        assertBadRequest(post(key, tooMany));
        assertBadRequest(post(key, List.of(Map.of("sourceRef", "r1", "name", "   "))));
    }

    // ---------- 夹具 ----------

    /** 造账号 + 挂角色 (null = 不挂) + 建密钥, 返回 Bearer 明文 */
    private String bearer(String username, String roleKey) {
        Long userId = resetUser(username, "AI客户解析·" + username);
        if (roleKey != null) {
            bindRole(userId, roleKey);
        }
        return createKey(userId, "客户解析").key();
    }

    private String resolve(String rawKey, List<Map<String, String>> items) {
        ResponseEntity<String> resp = post(rawKey, items);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private ResponseEntity<String> post(String rawKey, List<Map<String, String>> items) {
        return rest.exchange(PATH, HttpMethod.POST, new HttpEntity<>(Map.of("items", items),
                bearerHeader(rawKey)), String.class);
    }

    private void insertCustomer(String code, String name, String shortName) {
        jdbc.update("delete from cus_customer where code = ?", code);
        jdbc.update("""
                insert into cus_customer (code, name, short_name, status, biz_owners, biz_owner)
                values (?, ?, ?, 0, '[]'::jsonb, '管理员')
                """, code, name, shortName);
    }

    private void insertDeletedCustomer(String code, String name) {
        jdbc.update("delete from cus_customer where code = ?", code);
        jdbc.update("""
                insert into cus_customer (code, name, status, biz_owners, biz_owner, deleted)
                values (?, ?, 0, '[]'::jsonb, '管理员', true)
                """, code, name);
    }

    private static Map<String, Object> itemAt(String body, int index) {
        List<Map<String, Object>> items = JsonPath.read(body, "$.data.items");
        return items.get(index);
    }

    private static void assertNeedsInput(String body) {
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(code(body)).isEqualTo("AI-0009");
        assertThat((Boolean) JsonPath.read(body, "$.retryable")).isFalse();
    }

    private static void assertNotFound(String body) {
        assertNeedsInput(body);
        Map<String, Object> item = itemAt(body, 0);
        assertThat(item).containsEntry("status", "NOT_FOUND")
                .containsEntry("code", "CUSTOMER_NOT_FOUND")
                .containsEntry("message", "未找到匹配项");
        assertThat(JsonPath.<List<Object>>read(body, "$.data.items[0].candidates")).isEmpty();
    }

    private static void assertForbidden(ResponseEntity<String> resp) {
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        String body = resp.getBody();
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("FORBIDDEN");
        assertThat(code(body)).isEqualTo("AI-0008");
        assertThat((String) JsonPath.read(body, "$.message")).isEqualTo("无权执行该操作");
        assertThat((Boolean) JsonPath.read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Object>read(body, "$.data")).isNull();
    }

    private static void assertBadRequest(ResponseEntity<String> resp) {
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = resp.getBody();
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("NEEDS_INPUT");
        assertThat(code(body)).isEqualTo("AI-0003");
        assertThat((Boolean) JsonPath.read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Object>read(body, "$.data")).isNull();
    }
}
