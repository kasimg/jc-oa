package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户域读端点 HTTP 级测试 (B2 样板批): GET /api/customers、GET /api/contracts ——
 * 端点可用性 + 壳形状 {rows, hiddenColumns} + 行裁语义; 双轨对拍的本体已在
 * {@link com.jc.oa.permission.ReadGateParityTest} 纯函数级兜住, 这里钉的是 HTTP 层:
 * customers 行 = 列表行包 (砍 contact/phone/projects/ar 四键, Q-6 拆分的形状钉),
 * contracts 端点行 ≡ 聚合 tables.contracts (同 View 两口一源), employee denyBases 整键不发。
 */
public class CustomerDomainReadEndpointTest extends CustomerTestSupport {

    /** 自建自清: cus_customer.name uk 全表唯一, 夹具客户不删会静默顶掉他类同名造数 (AR 域端点夹具曾撞) */
    @AfterEach
    void removeFixtureCustomer() {
        jdbc.update("delete from cus_customer where code = 'EP-CUST-1'");
    }

    @Test
    @SuppressWarnings("unchecked")
    void customersEndpointServesListRowPackage() {
        insertCustomer("EP-CUST-1", "端点冒烟客户");
        String body = get("/api/customers", cookie);
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        Map<String, Object> row = rows.stream()
                .filter(r -> "EP-CUST-1".equals(r.get("code"))).findFirst().orElseThrow();
        // 列表行包: 页面消费面在 (列表列+详情渲染+看板+跨域 join 四键)
        assertThat(row).containsKeys("id", "code", "name", "short", "industry",
                "bizOwners", "status", "note", "createdAt", "invoices");
        // Q-6 砍键钉: contact/phone 全站零渲染, projects/ar 前端零消费 (列表页从他域现算)
        assertThat(row).doesNotContainKeys("contact", "phone", "projects", "ar");
        // 壳另一半: hiddenColumns 与聚合 columnAcl 同语义 (形状钉, 键有无随角色基线)
        assertThat(JsonPath.<Map<String, Object>>read(body, "$.data.hiddenColumns")).isNotNull();
    }

    // B9b 登记: 原「contracts 端点 ≡ 聚合逐字节」对拍格随聚合壳退役删除 —— 端点行为零改动,
    // 字节级形状由金片 face1 (contracts/suppliers) 存真承载

    @Test
    @SuppressWarnings("unchecked")
    void employeeIsDeniedCustomersAndContractsTrimmedToScope() {
        // 测试库只跑 Flyway: 角色行是 V4 旧键 (staff), seed 改名链这里手工补 (NarrowedView 同款)
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        String empCookie = login(asUserWithRole("cust_read_emp", "客户域读端点·员工", "employee"));
        // ADR 0027 工单 03: customers 移除 employee denyBases 改 serverFiltered, 两签均无 → 空集 []
        assertThat(JsonPath.<List<Object>>read(get("/api/customers", empCookie), "$.data.rows")).isEmpty();
        // contracts mine scope 连带行裁: 员工无项目归属 → 键在行空 (0 行合法, 与 projects 同判)
        assertThat(JsonPath.<List<Object>>read(get("/api/contracts", empCookie), "$.data.rows")).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void pmIsDeniedCustomerKeysEndpointAndAggregate() {
        // 测试库 pm 角色行 V4 即 role_key='pm' (employee 才有 staff→employee 改名链), 直接挂载
        String pmCookie = login(asUserWithRole("cust_read_pm", "客户域读端点·项目经理", "pm"));
        // ADR 0027 工单 03: customers/custMap 移除 pm denyBases 改 serverFiltered + 显式权限点控制,
        // 无对应权限点 → 空集 []
        assertThat(JsonPath.<List<Object>>read(get("/api/customers", pmCookie), "$.data.rows")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(get("/api/custMap", pmCookie), "$.data.rows")).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void hrSeesAliasInsteadOfRealName() {
        insertCustomer("EP-CUST-1", "端点冒烟客户");
        String hrCookie = login(asUserWithRole("cust_read_hr", "客户域读端点人事", "hr"));
        List<Map<String, Object>> rows = JsonPath.parse(get("/api/customers", hrCookie)).read("$.data.rows");
        Map<String, Object> row = rows.stream()
                .filter(r -> "EP-CUST-1".equals(r.get("code"))).findFirst().orElseThrow();
        // hr 无 customers.name/short 基线 → 登记默认 MASK → 别名表换代号 (2026-10-31 F1:
        // 列表行包曾漏挂 @Masked, MASK 换装器跳过该字段 = 真名直出; 详情 View 一直正常)
        assertThat(row.get("name")).isEqualTo("EP-CUST-1");
        // 0a7b0d87 R5 翻案: short 保真下发, 该行简称列为空 → 空串不换代号 (掩码档吃空串,
        // MaskParityTest 双向钉); 旧行为 = 装配期回退全称再进 MASK, 回退值绕过 name 泄真名链已退役
        assertThat(row.get("short")).isEqualTo("");
    }

    // ---------- 夹具 ----------

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 现建账号并挂预置角色 (NarrowedViewIntegrationTest 同款, 测试库只跑 Flyway 角色恒在) */
    private String asUserWithRole(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode("CustRead123"));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, "CustRead123");
    }
}
