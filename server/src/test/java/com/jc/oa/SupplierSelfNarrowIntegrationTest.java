package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * L22 supplier/self 行级白名单 (SRC Rbac.java:429-443): 供应商身份 (sid 非空) 视角的 bootstrap
 * 只发白名单键、白名单键行内归属裁 —— sid 两级解析各有真库腿: ① sup_contact.user_id 反查
 * (挂 supplier 角色的演示账号, 非 s00xx 形状); ② 门户账号编号约定 s00xx (无角色 NO_ROLE 会话,
 * 门户激活即登录的形态)。对照腿: 无 sid 的普通员工 (无角色) suppliers 整键照发 (零影响)。
 * 供应商会话判据以角色为准 (2026-11-07 从严刀): 挂 supplier 角色但 sid 解析不出 (身份链断) 一键不发。
 */
public class SupplierSelfNarrowIntegrationTest extends OaIntegrationTest {

    private static final String PASSWORD = "SelfN22x";

    @Autowired
    TestRestTemplate rest;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PasswordEncoder passwordEncoder;

    private String portalCookie;
    private String linkedCookie;
    private String employeeCookie;

    @BeforeEach
    void seedSupplierRowsAndSessions() {
        jdbc.execute("update sys_role set role_key = 'pdirector' where role_key = 'project-director'");
        jdbc.execute("update sys_role set role_key = 'bdirector' where role_key = 'business-director'");
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        seedSupplierRows();
        seedProjectsAndContacts();
        portalCookie = login("s9702");
        linkedCookie = login("n22link");
        employeeCookie = login("n22emp");
    }

    /** 两个供应商档案 (9702 编号约定级 / 9703 联系人挂载级); NOT NULL 列照 ProjectTestSupport 全清单 */
    private void seedSupplierRows() {
        jdbc.update("delete from sup_contact where supplier_id in (9702, 9703)");
        jdbc.update("delete from sup_supplier where id in (9702, 9703)");
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, category, register_address,
                    registered_capital, founded_on, revenue_share_pct, vat_rate, special_invoice,
                    coop_agreement, person_id_type, person_id_no, person_id_expiry, status,
                    created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE
                values (9702, '自N22甲供应商', 1, '数据标注', '深圳市南山区', 100, '2020-01-01',
                    30, 6, true, true, '居民身份证', 'IDNO9702', '2030-12-31', 0, now(), now(), false),
                       (9703, '自N22乙供应商', 1, '数据标注', '深圳市福田区', 200, '2020-01-01',
                    30, 6, true, true, '居民身份证', 'IDNO9703', '2030-12-31', 0, now(), now(), false)
                """);
        resetSequence("sup_supplier");
    }

    /** 三个账号 + n22link 的联系人挂载 + 项目两行 (PRJ-SA 计价行挂 9702, PRJ-SB 不挂) */
    private void seedProjectsAndContacts() {
        Long portalUser = ensureUser("s9702", "自N22门户账号", 1, false);
        Long linkedUser = ensureUser("n22link", "自N22联系人账号", 1, true);
        // 普通员工 = 无角色会话 (基线落 employee)。换格登记 (2026-11-07 从严刀): 原挂 supplier 角色 ——
        // 「supplier 角色 + 无挂载」实为身份链断形状, 新判据下一键不发, 该形状改由 supplierRoleWithoutSidSeesNothing 钉
        ensureUser("n22emp", "自N22员工", 0, false);
        jdbc.update("delete from sup_contact where user_id in (?, ?)", portalUser, linkedUser);
        jdbc.update("insert into sup_contact (supplier_id, name, phone, contact_role, is_main, "
                        + "user_id, created_at, updated_at, deleted) values (?, '自N22联系人', '13900009703', 1, true, ?, now(), now(), false)",
                9703, linkedUser);
        jdbc.update("delete from prj_pricing where project_id in (9700004, 9700005)");
        jdbc.update("delete from prj_project where id in (9700004, 9700005)");
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (91880008, '自N22桩客户', 'SUPN-C9700', 0, '管理员', '管理员')
                on conflict (id) do nothing
                """);
        jdbc.update("""
                insert into prj_project (id, code, name, start_on, acceptance_stages, tags, status,
                    customer_id, pm, pms, biz_owners, biz_owner, insider_count, members, created_by, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE
                values (9700004, 'PRJ-SA', '自N22参与项目', DATE '2026-09-01', '[]'::jsonb, '[]'::jsonb, 1,
                    91880008, 'n22emp', '["n22emp"]'::jsonb, '["管理员"]'::jsonb, '管理员', 0, '[]'::jsonb, 1, now(), now(), false),
                       (9700005, 'PRJ-SB', '自N22无关项目', DATE '2026-09-01', '[]'::jsonb, '[]'::jsonb, 1,
                    91880008, 'n22emp', '["n22emp"]'::jsonb, '["管理员"]'::jsonb, '管理员', 0, '[]'::jsonb, 1, now(), now(), false)
                """);
        resetSequence("prj_project");
        jdbc.update("insert into prj_pricing (project_id, supplier_id, est_qty, done_qty, "
                + "supplier_headcount, sort_no) values (9700004, 9702, 0, 0, 0, 0)");

        portalCookie = login("s9702");
        linkedCookie = login("n22link");
        employeeCookie = login("n22emp");
    }

    @Test
    @DisplayName("门户形态 (s9702, NO_ROLE 会话, 编号约定级): suppliers 只见自己档")
    void portalAccountSeesOnlyOwnSupplierRow() {
        assertThat(rows(portalCookie, "suppliers")).extracting(s -> s.get("id")).containsExactly("S-9702");
    }

    @Test
    @DisplayName("联系人挂载级 (n22link, supplier 角色): suppliers 只见 user_id 反查出的档案")
    void linkedAccountResolvesSidViaContactUserId() {
        assertThat(rows(linkedCookie, "suppliers")).extracting(s -> s.get("id")).containsExactly("S-9703");
    }

    @Test
    @DisplayName("projects 行裁: parties (prj_pricing 实查分组) 含自己档案号的项目才发")
    void projectsNarrowedByPartyMembership() {
        assertThat(rows(portalCookie, "projects")).extracting(p -> p.get("id")).containsExactly("PRJ-SA");
    }

    @Test
    @DisplayName("白名单外整键不发: coAccounts/customers/bankFlows/expTree/costHook 一律 rows=null")
    void keysOutsideWhitelistAreOmittedEntirely() {
        for (String key : List.of("coAccounts", "customers", "bankFlows", "expTree", "expMap", "costHook")) {
            assertThat(rows(portalCookie, key)).as("白名单外键 " + key).isNull();
        }
    }

    @Test
    @DisplayName("白名单原样键: messages/DICT 照发 (供应商自己是审批链上的节点)")
    void passThroughKeysStayPresent() {
        assertThat(rows(portalCookie, "messages")).isNotNull(); // 键在即照发 (本测试不种消息, 行可空)
        // DICT 复合键: rows 装映射单对象 (B9a 壳形), 端点照发断言只判键在非 null
        assertThat(rowsRaw(portalCookie, "DICT")).isNotNull();
    }

    @Test
    @DisplayName("对照: 无 sid 的普通员工 suppliers 整键照发 (self 白名单零误伤)")
    void employeeWithoutSidKeepsSuppliersVerbatim() {
        assertThat(rows(employeeCookie, "suppliers").size()).isGreaterThanOrEqualTo(2);
    }

    @Test
    @DisplayName("供应商角色但 sid 解析不出 (身份链断): 白名单键与白名单外键一律 rows=null, 不落内部视图")
    void supplierRoleWithoutSidSeesNothing() {
        // user_type=1 + 非 s00xx 用户名 + 无联系人挂载 → sid 两级都解析不出; 修前按内部视图整键照发
        ensureUser("n22nosid", "自N22身份链断", 1, true);
        String broken = login("n22nosid");
        for (String key : List.of("suppliers", "projects", "customers", "messages", "DICT")) {
            assertThat(rowsRaw(broken, key)).as("身份链断 " + key).isNull();
        }
    }

    // ---------- 夹具 ----------

    /** 现建账号; withRole=true 挂 supplier 角色 (role_key='supplier'), 否则 NO_ROLE 会话 */
    private Long ensureUser(String username, String nickname, int userType, boolean withRole) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        Long userId;
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, ?, 0, ?, false, now(), now(), false)
                    """, username, nickname, userType, passwordEncoder.encode(PASSWORD));
            userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        } else {
            userId = ids.get(0);
        }
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        if (withRole) {
            Long roleId = jdbc.queryForObject(
                    "select id from sys_role where role_key = 'supplier'", Long.class);
            jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?) "
                    + "on conflict (user_id, role_id) do nothing", userId, roleId);
        }
        return userId;
    }

    private String login(String username) {
        return loginSession(username, PASSWORD);
    }

    /** 读端点行 (B9b 端点轨): GET /api/<key> 的 $.data.rows 原形 (DICT 等复合键 = 映射对象);
     *  白名单外整键不发 = rows null */
    private Object rowsRaw(String cookie, String key) {
        ResponseEntity<String> resp = rest.exchange("/api/" + key, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return JsonPath.parse(resp.getBody()).read("$.data['rows']", Object.class);
    }

    /** 行数组键的 rows (cast 版, 供 extracting) */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> rows(String cookie, String key) {
        return (List<Map<String, Object>>) rowsRaw(cookie, key);
    }
}
