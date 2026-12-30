package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商域读端点 HTTP 级测试 (B8b, 照 B8a 样板三件套): GET /api/suppliers —— 端点≡聚合逐字节
 * (同一 {@code SupplierRowView} 注解 View 对象树, 详情 View 全量直发零可砍) + scope=all 员工档
 * 全量照发钉。供应商主档自身无跨域显示键零 Q-C 落点 (B8b 勘察如实报)。
 */
public class SupplierDomainReadEndpointTest extends SupplierTestSupport {

    // 夹具 id 用全仓唯一段 9791/9792 (D2): 9702 曾与 SupplierSelfNarrowIntegrationTest 撞档,
    // insertSupplier 的 on conflict do nothing 静默不插 → 断言随执行序漂; 用完即清不留行
    private static final long FIXTURE_SUPPLIER_A = 9791L;
    private static final long FIXTURE_SUPPLIER_B = 9792L;

    @Test
    void endpointMatchesAggregateByteForByte() {
        try {
            insertSupplier(FIXTURE_SUPPLIER_A, "读端点·供应商甲", 2);
            List<Map<String, Object>> endpointRows = JsonPath.parse(get("/api/suppliers", cookie)).read("$.data.rows");
            Object aggregateRows = rows("suppliers");
            assertThat(aggregateRows).isNotNull();
            assertThat(JsonPath.parse(endpointRows).jsonString())
                    .isEqualTo(JsonPath.parse(aggregateRows).jsonString());
            // hiddenColumns 在场 (形状钉); 三金额格 HIDE money 为 B1b 存量登记, admin 档恒空壳
            assertThat(JsonPath.<Map<String, Object>>read(get("/api/suppliers", cookie), "$.data.hiddenColumns"))
                    .isNotNull();
        } finally {
            jdbc.update("delete from sup_supplier where id = ?", FIXTURE_SUPPLIER_A);
        }
    }

    @Test
    void employeeGetsFullRows() {
        // 测试库只跑 Flyway: 角色行是 V4 旧键 (staff), seed 改名链这里手工补 (B5/B6/B7/B8a 同款)
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        try {
            insertSupplier(FIXTURE_SUPPLIER_B, "读端点·供应商乙", 2);
            String empCookie = login(asUserWithRole("sup_read_emp", "供应商读端点·员工", "employee"));
            List<Map<String, Object>> rows = JsonPath.parse(get("/api/suppliers", empCookie)).read("$.data.rows");
            // scope=all readRoles=* 员工档全量照发 (同类首用例的桩行同库在途, 按行含钉不钉绝对行数)
            assertThat(rows).anySatisfy(r -> assertThat(r).containsEntry("name", "读端点·供应商乙"));
        } finally {
            jdbc.update("delete from sup_supplier where id = ?", FIXTURE_SUPPLIER_B);
        }
    }

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String asUserWithRole(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode("SupRead123"));
        } else {
            jdbc.update("update sys_user set password = ? where id = ?",
                    passwordEncoder.encode("SupRead123"), ids.get(0));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, "SupRead123");
    }
}
