package com.jc.oa;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.system.mapper.SysUserMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 组织形态层 4a 段 2 集成测试: 租户开关 7 键形状 + 缺行兜底;
 * 数据范围 dept/work_area 树形状、select_all 派生、整类覆盖保存与非法入参拒绝。
 * 测试库只跑 Flyway (V135 已种 7 开关 + 四类全选), 部门/区域夹具走 9300+ 段自建自清。
 */
@Tag("data-safety")
class OrgSwitchScopeTest extends OaIntegrationTest {

    private static final String SMOKE_USER = "org_smoke";
    private static final String SMOKE_NAME = "组织开关范围冒烟账号";
    private static final String SMOKE_PASSWORD = "OrgSmoke123";

    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private SysUserMapper sysUserMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private ObjectMapper jsonMapper;

    @BeforeEach
    void setUp() {
        resetSwitchAndScope();
        login();
    }

    /** 开关: 扁平对象只含 7 个 snake_case 布尔键, 种子 used_work_type=true */
    @Test
    void switchsAreFlatSevenBooleanKeys() {
        JsonNode data = switchData();
        assertThat(data.isObject()).isTrue();
        assertThat(data.size()).isEqualTo(7);
        assertThat(fieldNames(data)).containsExactlyInAnyOrder("used_contract_company",
                "used_emp_no", "used_job_group", "used_job_level", "used_work_city",
                "used_work_place", "used_work_type");
        assertThat(data.path("used_work_type").asBoolean()).isTrue();
        for (String key : List.of("used_contract_company", "used_emp_no", "used_job_group",
                "used_job_level", "used_work_city", "used_work_place")) {
            assertThat(data.path(key).asBoolean()).as(key).isFalse();
        }
    }

    /** 开关: 缺行不塌形状, 该键按 false 兜底 */
    @Test
    void missingSwitchRowFallsBackToFalse() {
        jdbc.update("delete from hros_org_switch where switch_key = 'used_emp_no'");
        JsonNode data = switchData();
        assertThat(data.size()).isEqualTo(7);
        assertThat(data.path("used_emp_no").isBoolean()).isTrue();
        assertThat(data.path("used_emp_no").asBoolean()).isFalse();
    }

    /** 范围: dept/work_area 树形状 + select_all=true 派生全勾; 另两类恒空对象 */
    @Test
    void scopeInfoBuildsTreesAndEmptyCategories() {
        insertDept(9301L, null, "范围根部门", 1);
        insertDept(9302L, 9301L, "范围子部门", 2);
        insertDept(9303L, 9302L, "范围孙部门", 3);
        insertArea(9311L, null, "范围华北", 1, 1);
        insertArea(9312L, 9311L, "范围北京", 2, 2);

        JsonNode data = scopeInfo();
        JsonNode dept = data.path("dept");
        assertThat(dept.path("select_all").asBoolean()).isTrue();
        JsonNode root = findNode(dept.path("objs"), "9301");
        assertThat(root).isNotNull();
        assertThat(root.path("sup_department_id").isNull()).isTrue();
        assertThat(root.path("name").asText()).isEqualTo("范围根部门");
        assertThat(root.path("level").asInt()).isEqualTo(1);
        assertThat(root.path("sort").asInt()).isEqualTo(1);
        assertThat(root.path("is_select").asBoolean()).isTrue();
        JsonNode child = root.path("list").get(0);
        assertThat(child.path("sup_department_id").asText()).isEqualTo("9301");
        assertThat(child.path("level").asInt()).isEqualTo(2);
        JsonNode grandChild = child.path("list").get(0);
        assertThat(grandChild.path("id").asText()).isEqualTo("9303");
        assertThat(grandChild.path("level").asInt()).isEqualTo(3);

        JsonNode areaRoot = findNode(data.path("work_area").path("objs"), "9311");
        assertThat(areaRoot).isNotNull();
        assertThat(areaRoot.path("level").asInt()).isEqualTo(1);
        assertThat(areaRoot.path("list").get(0).path("sup_department_id").asText())
                .isEqualTo("9311");
        assertThat(data.path("contract_company").size()).isZero();
        assertThat(data.path("business_line").size()).isZero();
    }

    /** 范围: 整类覆盖保存 (去重 → 单行), 读口逐节点派生 is_select; 再存全选清空明细 */
    @Test
    void scopeUpdateOverwritesWholeCategory() {
        insertDept(9301L, null, "范围根部门", 1);
        insertDept(9302L, 9301L, "范围子部门", 2);
        insertDept(9303L, 9302L, "范围孙部门", 3);

        String saved = post("/api/org/scope/update", Map.of("scopeType", "dept",
                "selectAll", false, "objectIds", List.of("9302", "9302")));
        assertThat(code(saved)).isEqualTo("OK");
        JsonNode dept = scopeInfo().path("dept");
        assertThat(dept.path("select_all").asBoolean()).isFalse();
        JsonNode root = findNode(dept.path("objs"), "9301");
        assertThat(root).isNotNull();
        assertThat(root.path("is_select").asBoolean()).isFalse();
        JsonNode child = root.path("list").get(0);
        assertThat(child.path("is_select").asBoolean()).isTrue();
        assertThat(child.path("list").get(0).path("is_select").asBoolean()).isFalse();
        assertThat(countObjects("dept")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select object_id from hros_data_scope_object where scope_type = 'dept'", Long.class))
                .isEqualTo(9302L);

        String restored = post("/api/org/scope/update", Map.of("scopeType", "dept",
                "selectAll", true, "objectIds", List.of()));
        assertThat(code(restored)).isEqualTo("OK");
        assertThat(countObjects("dept")).isZero();
        JsonNode again = scopeInfo().path("dept");
        assertThat(again.path("select_all").asBoolean()).isTrue();
        JsonNode againRoot = findNode(again.path("objs"), "9301");
        assertThat(againRoot).isNotNull();
        assertThat(againRoot.path("is_select").asBoolean()).isTrue();
    }

    /** 范围: 非法类型 / 非法 id / 无实体源的具体对象一律拒绝且不落库 */
    @Test
    void scopeUpdateRejectsInvalidInput() {
        insertDept(9301L, null, "范围根部门", 1);
        assertThat(code(post("/api/org/scope/update", Map.of("scopeType", "bogus",
                "selectAll", true, "objectIds", List.of())))).isEqualTo("ORG-1089");
        assertThat(code(post("/api/org/scope/update", Map.of("scopeType", "dept",
                "selectAll", false, "objectIds", List.of("not-a-number")))))
                .isEqualTo("ORG-1090");
        assertThat(code(post("/api/org/scope/update", Map.of("scopeType", "dept",
                "selectAll", false, "objectIds", List.of("999999")))))
                .isEqualTo("ORG-1090");
        assertThat(code(post("/api/org/scope/update", Map.of("scopeType", "contract_company",
                "selectAll", false, "objectIds", List.of("9301")))))
                .isEqualTo("ORG-1090");
        assertThat(countObjects("dept")).isZero();
        assertThat(scopeInfo().path("dept").path("select_all").asBoolean()).isTrue();
    }

    // ---- 夹具与 HTTP 帮手 ----

    private void resetSwitchAndScope() {
        cleanTables("hros_data_scope_object");
        jdbc.update("update hros_data_scope_setting set select_all = true");
        jdbc.update("delete from hros_department where id between 9300 and 9399");
        jdbc.update("delete from hros_work_area where id between 9300 and 9399");
        cleanTables("hros_org_switch");
        jdbc.update("""
                insert into hros_org_switch (switch_key, switch_value) values
                ('used_job_group', false), ('used_job_level', false), ('used_work_city', false),
                ('used_work_place', false), ('used_contract_company', false), ('used_emp_no', false),
                ('used_work_type', true)
                """);
    }

    private void login() {
        ensureUser(SMOKE_USER, SMOKE_NAME, SMOKE_PASSWORD);
        grantAdminRole(SMOKE_USER);
        authSession(SMOKE_USER, SMOKE_PASSWORD);
    }

    private JsonNode switchData() {
        return json(get("/api/org/switchs")).path("data");
    }

    private JsonNode scopeInfo() {
        return json(get("/api/org/scope/info")).path("data");
    }

    private int countObjects(String scopeType) {
        Integer count = jdbc.queryForObject(
                "select count(*) from hros_data_scope_object where scope_type = ?",
                Integer.class, scopeType);
        return count == null ? 0 : count;
    }

    /** 递归按 id 找节点 (测试库 V101 另有种子部门, 不能按 objs[0] 取) */
    private static JsonNode findNode(JsonNode nodes, String id) {
        for (JsonNode node : nodes) {
            if (id.equals(node.path("id").asText())) {
                return node;
            }
            JsonNode found = findNode(node.path("list"), id);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private JsonNode json(String body) {
        try {
            return jsonMapper.readTree(body);
        } catch (JsonProcessingException e) {
            throw new AssertionError("响应不是合法 JSON", e);
        }
    }

    private void insertDept(long id, Long parentId, String name, int sort) {
        jdbc.update("""
                insert into hros_department (id, parent_id, name, category, status, sort,
                    created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, 2, 2, ?, now(), now(), false)
                """, id, parentId, name, sort);
    }

    private void insertArea(long id, Long parentId, String name, int level, int sort) {
        jdbc.update("""
                insert into hros_work_area (id, parent_id, name, level, sort,
                    created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?, ?, now(), now(), false)
                """, id, parentId, name, level, sort);
    }
}
