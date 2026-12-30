package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

/**
 * 写闸真 HTTP 行为 (批 3, 设计稿 §9 批 3「行为变化 = 无点角色写被拒; 验收逐域写链冒烟双账号」):
 * 同一写端点逐身份判 —— 测试库无载体点的角色被 403; 挂上树点后放行; admin 基线恒通;
 * 点闸放行后 SupplierApply 金额防篡改闸 (§6-③) 再按操作人 money 权限收一道。
 * 请求体最小合法化, 用 403 / 200 的分叉判「过闸/被拦」, 不依赖业务数据形态。
 */
@Tag("data-safety")
public class WriteGateIntegrationTest extends OaIntegrationTest {

    private static final String PASSWORD = "Gate123";

    @Autowired
    TestRestTemplate rest;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PasswordEncoder passwordEncoder;

    private String bizCookie;
    private String adminCookie;

    @BeforeEach
    void seedRolesAndCustomer() {
        // 测试库只跑 Flyway, 预置角色 key 是 V4 旧名 (与 NarrowedViewIntegrationTest 同款对齐)
        jdbc.execute("update sys_role set role_key = 'pdirector' where role_key = 'project-director'");
        jdbc.execute("update sys_role set role_key = 'bdirector' where role_key = 'business-director'");
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");

        jdbc.update("delete from cus_customer where id = 9700002");
        jdbc.update("""
                insert into cus_customer (id, name, code, short_name, status, biz_owners, biz_owner, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE
                values (9700002, '门禁测试客户', 'C991', '门测', 0, '管理员', '管理员', now(), now(), false)
                """);
        // 每次重置: business 角色载体无点 (默认拒) / money 闸验证用角色载体带 supplier.edit
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key in ('business', 'gate_money'))");

        bizCookie = login(asUserWithRole("gate_biz", "gate_biz", "business"));
        adminCookie = login(asUserWithRole("gate_admin", "gate_admin", "admin"));
    }

    /**
     * 收尾撤桩 (2026-11-12 跨类数据污染同债): treePointGrantsPassage/fileUpload 两例给
     * business 载体回插的 base='pm' 行若残留, baseOf 不再回落 role_key='business',
     * 基线行查不到 field_acl_base.pm 里没有的 suppliers.legal 等格 → 落登记默认 HIDE,
     * 后跑的供应商字段 ACL 类 (SupplierChangeReqFieldAclTest) business 档证件值消失
     * (main 全量实测同红, fork 分配顺序时隐时现)。测试库不灌 seed, business 载体的
     * fresh 态 = 无行 (回落 role_key), 删行即还原; 类内 BeforeEach 恒先删, 不受影响。
     */
    @AfterEach
    void unseedBusinessCarrier() {
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key in ('business', 'gate_money'))");
    }

    @Test
    @DisplayName("无载体点的角色 (business, 测试库) 调挂点写端点 → 403 + AUTH-403")
    void roleWithoutPointsIsDenied() {
        ResponseEntity<String> resp = post(bizCookie, "/api/customer/status",
                Map.of("id", "9700002", "status", "停用"));
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        assertThat(resp.getBody()).contains("AUTH-403");
    }

    @Test
    @DisplayName("同一角色 seed 上树点 (act:customer.edit) 后放行, status 推进生效")
    void treePointGrantsPassage() {
        seedRoleCarrier("business", "pm", List.of("act:customer.edit"));
        bizCookie = login(asUserWithRole("gate_biz", "gate_biz", "business"));
        ResponseEntity<String> resp = post(bizCookie, "/api/customer/status",
                Map.of("id", "9700002", "status", "停用"));
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody()).contains("\"code\":\"OK\"");
        assertThat(jdbc.queryForObject(
                "select status from cus_customer where id = 9700002", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("admin 基线恒通: 无树点无若依点也放行 (管理员不受勾选影响)")
    void adminBaseAlwaysPasses() {
        ResponseEntity<String> resp = post(adminCookie, "/api/customer/status",
                Map.of("id", "9700002", "status", "停用"));
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(jdbc.queryForObject(
                "select status from cus_customer where id = 9700002", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("NO_GATE 端点 (bases=[\"*\"]) 无会话语义不判点: 登录链照常 200")
    void noGatePathUntouched() {
        loginSession("gate_biz", PASSWORD);
    }

    @Test
    @DisplayName("上线线 L14: /api/file/upload 出 NO_GATE 挂六点 —— 无点角色 403, 补 act:reim.apply 后真落盘")
    void fileUploadRequiresABusinessPoint() {
        ResponseEntity<String> denied = upload(bizCookie, "reim", "门禁无点件.pdf");
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getBody()).contains("AUTH-403");

        seedRoleCarrier("business", "pm", List.of("act:reim.apply"));
        bizCookie = login(asUserWithRole("gate_biz", "gate_biz", "business"));
        ResponseEntity<String> okResp = upload(bizCookie, "reim", "门禁带点件.pdf");
        assertThat(okResp.getStatusCode().value()).isEqualTo(200);
        assertThat(okResp.getBody()).contains("\"code\":\"OK\"").contains("reim/");
        // admin 基线恒通 (同一枚端点不因挂点把自己关在门外)
        assertThat(upload(adminCookie, "reim", "门禁管理员件.pdf").getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("金额防篡改 (§6-③): 点闸放行后 money=false 的操作改注册资本, 库值不动")
    void moneyGuardKeepsOldValueForMoneyLessOperator() {
        seedSupplierRow();
        // 自定义角色: base=pm (money=false) + supplier.edit 树点 —— 「有点但无钱」组合,
        // 点闸放行进 service, moneyGuard 取库内旧值 (dev 矩阵 supplier.edit 持有者全 money=true,
        // 这里造出该组合正是要钉「判操作人权限, 不是判键在不在请求里」的回归)
        jdbc.update("delete from sys_user_role where role_id in "
                + "(select id from sys_role where role_key = 'gate_money')");
        jdbc.update("delete from sys_role where role_key = 'gate_money'");
        jdbc.update("""
                insert into sys_role (name, role_key, order_num, data_scope, status, is_preset)
                values ('金额闸验证', 'gate_money', 999, 1, 0, false)
                """);
        seedRoleCarrier("gate_money", "pm", List.of("act:supplier.edit"));
        String cookie = login(asUserWithRole("gate_muser", "gate_muser", "gate_money"));

        post(cookie, "/api/supplier/save", Map.of("id", "S-9700002", "name", "门禁供应商",
                "capital", "99990000"));
        BigDecimal kept = jdbc.queryForObject(
                "select registered_capital from sup_supplier where id = 9700002", BigDecimal.class);
        assertThat(kept).isEqualByComparingTo("123000");
    }

    @Test
    @DisplayName("金额防篡改对照: money=true (admin 基线) 显式提交注册资本, 生效")
    void moneyGuardLetsMoneyedOperatorWrite() {
        seedSupplierRow();
        post(adminCookie, "/api/supplier/save", Map.of("id", "S-9700002", "name", "门禁供应商",
                "capital", "88880000"));
        BigDecimal written = jdbc.queryForObject(
                "select registered_capital from sup_supplier where id = 9700002", BigDecimal.class);
        assertThat(written).isEqualByComparingTo("88880000");
    }

    // ---------- 夹具 ----------

    private void seedSupplierRow() {
        jdbc.update("delete from sup_supplier where id = 9700002");
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, register_address,
                    founded_on, revenue_share_pct, vat_rate, special_invoice, coop_agreement,
                    person_id_type, person_id_no, person_id_expiry, status, registered_capital,
                    created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE
                values (9700002, '门禁供应商', 1, false, '软件开发', '测试地址',
                    '2020-01-01', 30.00, 13, false, false, '身份证', '119000000001',
                    '2030-12-31', 0, 123000, now(), now(), false)
                """);
    }

    /** 给角色 upsert 实例层载体 (base + 树点), 语义与 db/seed/auth.sql §4 同构 */
    private void seedRoleCarrier(String roleKey, String base, List<String> acts) {
        String points = acts.stream().map(a -> "\"" + a + "\"")
                .reduce((a, b) -> a + "," + b).orElse("");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id, ('{"base":"%s","points":[%s]}'::jsonb)
                from sys_role r where r.role_key = ?
                on conflict (biz_object, biz_id)
                do update set data = excluded.data, deleted = false
                """.formatted(base, points), roleKey);
    }

    private String asUserWithRole(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode(PASSWORD));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?) "
                + "on conflict (user_id, role_id) do nothing", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, PASSWORD);
    }

    private ResponseEntity<String> post(String cookie, String path, Object body) {
        return rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(cookie)), String.class);
    }

    /** multipart 上传夹具 (写闸在 preHandle 判, 与请求体形状无关, 正腿才需要真文件名落盘) */
    private ResponseEntity<String> upload(String cookie, String biz, String fileName) {
        HttpHeaders part = new HttpHeaders();
        part.setContentType(MediaType.APPLICATION_PDF);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("biz", biz);
        form.add("file", new HttpEntity<>(new NamedBytes("GATE-BYTES".getBytes(), fileName), part));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.add(HttpHeaders.COOKIE, cookie);
        return rest.exchange("/api/file/upload", HttpMethod.POST, new HttpEntity<>(form, headers), String.class);
    }

    private static class NamedBytes extends ByteArrayResource {

        private final String fileName;

        NamedBytes(byte[] bytes, String fileName) {
            super(bytes);
            this.fileName = fileName;
        }

        @Override
        public String getFilename() {
            return fileName;
        }
    }
}
