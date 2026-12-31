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
 * 员工批量匹配集成测试 (计划档 §3.1 B E1–E8): 显示名匹配 / 同名歧义 / username 消歧 /
 * 四类账号不进池 / onDuty 判据 / 403 权限拒 / 入参校验。夹具自建自清 (sys_user/hros_employee)。
 */
class AiEmployeeResolveTest extends AiTestSupport {

    private static final String PATH = "/api/ai/v1/employees/resolve";

    @BeforeEach
    void cleanAiKeys() {
        cleanTables("ai_api_key");
    }

    @AfterEach
    void removeFixtures() {
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username like 'aie_%')");
        jdbc.update("delete from hros_employee where emp_no like 'AIE-%'");
        jdbc.update("delete from sys_user where username like 'aie_%'");
    }

    @Test
    void e1MatchesDisplayNameAndReturnsCandidate() {
        Long userId = account("aie_e1_zs", "张三", "business");
        insertEmployee("AIE-E1", "张三", 2, userId);
        String body = resolve(keyOf(userId), List.of(Map.of("sourceRef", "e1", "name", "张三")));
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(code(body)).isEqualTo("OK");
        assertThat((Boolean) JsonPath.read(body, "$.retryable")).isFalse();
        assertThat(JsonPath.<Integer>read(body, "$.data.total")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.matched")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(body, "$.data.ambiguous")).isZero();
        assertThat(JsonPath.<Integer>read(body, "$.data.notFound")).isZero();
        assertThat(itemAt(body, 0)).containsEntry("sourceRef", "e1")
                .containsEntry("status", "MATCHED").containsEntry("code", "OK")
                .containsEntry("message", "成功");
        List<Map<String, Object>> candidates = JsonPath.read(body, "$.data.items[0].candidates");
        assertThat(candidates).hasSize(1);
        String expectedRoleName = jdbc.queryForObject(
                "select name from sys_role where role_key = 'business'", String.class);
        assertThat(candidates.get(0)).containsOnlyKeys("username", "displayName", "roleKey",
                        "roleName", "onDuty").containsEntry("username", "aie_e1_zs")
                .containsEntry("displayName", "张三").containsEntry("roleKey", "business")
                .containsEntry("roleName", expectedRoleName).containsEntry("onDuty", true);
    }

    @Test
    void e2SameDisplayNameGivesAmbiguousNeedsInput() {
        Long first = account("aie_e2_a", "李四", "business");
        account("aie_e2_b", "李四", "business");
        String body = resolve(keyOf(first), List.of(Map.of("sourceRef", "e1", "name", "李四")));
        assertNeedsInput(body);
        assertThat(JsonPath.<Integer>read(body, "$.data.ambiguous")).isEqualTo(1);
        assertThat(itemAt(body, 0)).containsEntry("status", "AMBIGUOUS")
                .containsEntry("code", "EMPLOYEE_AMBIGUOUS")
                .containsEntry("message", "匹配到多个候选, 请补充区分信息");
        List<Map<String, Object>> candidates = JsonPath.read(body, "$.data.items[0].candidates");
        assertThat(candidates).hasSize(2);
        assertThat(candidates.get(0).get("username")).isEqualTo("aie_e2_a");
        assertThat(candidates.get(1).get("username")).isEqualTo("aie_e2_b");
    }

    @Test
    void e3UsernameDisambiguatesSameDisplayName() {
        account("aie_e3_a", "李四", "business");
        Long second = account("aie_e3_b", "李四", "business");
        String body = resolve(keyOf(second), List.of(
                Map.of("sourceRef", "e3", "name", "李四", "username", "aie_e3_a")));
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(JsonPath.<Integer>read(body, "$.data.matched")).isEqualTo(1);
        List<Map<String, Object>> candidates = JsonPath.read(body, "$.data.items[0].candidates");
        assertThat(candidates).hasSize(1);
        assertThat(candidates.get(0).get("username")).isEqualTo("aie_e3_a");
    }

    @Test
    void e4UsernameNotInPoolGivesNotFound() {
        Long first = account("aie_e4_a", "李四", "business");
        account("aie_e4_b", "李四", "business");
        String body = resolve(keyOf(first), List.of(
                Map.of("sourceRef", "e4", "name", "李四", "username", "nobody")));
        assertNotFound(body);
        assertThat(JsonPath.<Integer>read(body, "$.data.notFound")).isEqualTo(1);
    }

    @Test
    void e5DisabledDeletedSupplierDemoAccountsNeverEnterPool() {
        insertRawUser("aie_e5_disabled", "隐形人", 0, 1, null, false);
        insertRawUser("aie_e5_deleted", "隐形人", 0, 0, null, true);
        insertRawUser("aie_e5_supplier", "隐形人", 1, 0, null, false);
        insertRawUser("aie_e5_demo", "隐形人", 0, 0, "演示: 沙箱账号", false);
        Long probe = account("aie_e5_probe", "探针账号", "business");
        assertNotFound(resolve(keyOf(probe), List.of(
                Map.of("sourceRef", "e5", "name", "隐形人"))));
    }

    @Test
    void e6UnboundAndLeftEmployeeAreMatchedWithOnDutyFalse() {
        Long unbound = account("aie_e6_unbound", "运维管理员", "business");
        Long left = account("aie_e6_left", "离职者", "business");
        insertEmployee("AIE-E6", "离职者", 4, left);
        String body = resolve(keyOf(unbound), List.of(
                Map.of("sourceRef", "u", "name", "运维管理员"),
                Map.of("sourceRef", "l", "name", "离职者")));
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("SUCCESS");
        assertThat(JsonPath.<Integer>read(body, "$.data.matched")).isEqualTo(2);
        for (int i = 0; i < 2; i++) {
            assertThat(itemAt(body, i)).containsEntry("status", "MATCHED");
        }
        assertThat(JsonPath.<Boolean>read(body, "$.data.items[0].candidates[0].onDuty")).isFalse();
        assertThat(JsonPath.<Boolean>read(body, "$.data.items[1].candidates[0].onDuty")).isFalse();
    }

    @Test
    void e7SupplierRoleGets403Forbidden() {
        Long supplier = account("aie_e7_sup", "供应商会话", "supplier");
        ResponseEntity<String> resp = post(keyOf(supplier), List.of(
                Map.of("sourceRef", "e7", "name", "供应商会话")));
        assertForbidden(resp);
    }

    @Test
    void e8InvalidBatchRejectedWithAi0003() {
        Long userId = account("aie_e8_user", "校验账号", "business");
        String key = keyOf(userId);
        List<Map<String, String>> tooMany = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            tooMany.add(Map.of("name", "批" + i));
        }
        assertBadRequest(post(key, List.of()));
        assertBadRequest(post(key, tooMany));
        assertBadRequest(post(key, List.of(Map.of("sourceRef", "e8", "name", "   "))));
    }

    // ---------- 夹具 ----------

    /** 复位账号 + 可选挂角色, 返回 userId */
    private Long account(String username, String nickname, String roleKey) {
        Long userId = resetUser(username, nickname);
        if (roleKey != null) {
            bindRole(userId, roleKey);
        }
        return userId;
    }

    /** 直插账号 (四类禁入池账号用), 不绑角色 */
    private void insertRawUser(String username, String nickname, int userType, int status,
            String remark, boolean deleted) {
        jdbc.update("delete from sys_user where username = ?", username);
        jdbc.update("""
                insert into sys_user (username, nickname, user_type, status, password,
                                      must_change_password, remark, deleted, created_at, updated_at)
                values (?, ?, ?, ?, ?, false, ?, ?, now(), now())
                """, username, nickname, userType, status, passwordEncoder.encode(USER_PW),
                remark, deleted);
    }

    /** 造绑定档案 (绑定链 sys_user_id; emp_no 前缀 AIE- 供清尾) */
    private void insertEmployee(String empNo, String empName, int workStatus, long userId) {
        jdbc.update("delete from hros_employee where emp_no = ?", empNo);
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, work_status, hire_date, sys_user_id)
                values (?, ?, 1, ?, current_date - 90, ?)
                """, empNo, empName, workStatus, userId);
    }

    private String keyOf(Long userId) {
        return createKey(userId, "员工解析").key();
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
                .containsEntry("code", "EMPLOYEE_NOT_FOUND")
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
