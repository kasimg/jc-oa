package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
 * FX6 杂散端点补闸真 HTTP 行为 (拆自 WriteGateIntegrationTest, 300 行上限倒逼分面):
 * next-code 挂目标域写点 (GET 动态闸, PointGate 判, 无点折 AUTH-403 信封); file/download
 * 归属闸 (路径首段关联域判该域点, 缺关联走任一上传点兜底)。判定矩阵见 WriteGatePolicyTest。
 * (flow approve 闸用例已随 V169 flow 写端点退役删除。)
 */
@Tag("data-safety")
public class WriteGateFx6IntegrationTest extends OaIntegrationTest {

    private static final String PASSWORD = "Gate123";

    @Autowired
    TestRestTemplate rest;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PasswordEncoder passwordEncoder;

    private String bizCookie;
    private String adminCookie;
    private String noneCookie;

    @BeforeEach
    void seedRoles() {
        // 自建无点角色 (预置角色 V14 已绑菜单 222 的有 flow:act, 借不动也不改共享夹具)
        jdbc.update("delete from sys_user_role where role_id in "
                + "(select id from sys_role where role_key = 'fx6staff')");
        jdbc.update("delete from sys_role_menu where role_id in "
                + "(select id from sys_role where role_key = 'fx6staff')");
        jdbc.update("delete from sys_role where role_key = 'fx6staff'");
        jdbc.update("""
                insert into sys_role (name, role_key, order_num, data_scope, status, is_preset)
                values ('FX6无点角色', 'fx6staff', 999, 1, 0, false)
                """);
        bizCookie = login(asUserWithRole("fx6_biz", "fx6_biz", "business"));
        adminCookie = login(asUserWithRole("fx6_admin", "fx6_admin", "admin"));
        noneCookie = login(asUserWithRole("fx6_none", "fx6_none", "fx6staff"));
    }

    /** 撤 business 载体 (base=pm 的桩) — 残留会让下游供应商 ACL 用例的 business 落到 pm 档 (同 WriteGateIntegrationTest 收尾) */
    @AfterEach
    void unseedBusinessCarrier() {
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key = 'business')");
    }

    @Test
    @DisplayName("FX6: next-code 挂目标域写点 —— 无点 AUTH-403, 域外点不串域, 目标域点放行")
    void nextCodePerDomainGate() {
        String urge = "/api/next-code?domain=settleUrge";
        // 无点 → AUTH-403 信封 (GET 动态闸, 业务异常恒 200)
        assertThat(get(bizCookie, urge).getBody()).contains("AUTH-403");
        // 挂 settle.urge (树点 can 形态) → 放行
        seedRoleCarrier("business", "pm", List.of("act:settle.urge"));
        bizCookie = login(asUserWithRole("fx6_biz", "fx6_biz", "business"));
        assertThat(get(bizCookie, urge).getBody()).contains("\"code\":\"OK\"");
        // 域外点不串域: 持 settle.urge 探 ar 域 → 仍拒 (目标域写点, 不是任一点)
        assertThat(get(bizCookie, "/api/next-code?domain=ar").getBody()).contains("AUTH-403");
        seedRoleCarrier("business", "pm", List.of("act:settle.urge", "act:ar.entry"));
        bizCookie = login(asUserWithRole("fx6_biz", "fx6_biz", "business"));
        assertThat(get(bizCookie, "/api/next-code?domain=ar").getBody()).contains("\"code\":\"OK\"");
        // admin 恒通
        assertThat(get(adminCookie, urge).getBody()).contains("\"code\":\"OK\"");
    }

    @Test
    @DisplayName("FX6: download 归属闸 —— 对应域点放行, 域外点不串域, 缺关联走挂点兜底")
    void downloadOwnershipGate() throws Exception {
        String settlePath = uploadForPath("settle", "归属闸结算件.pdf");
        String reimPath = uploadForPath("reim", "归属闸报销件.pdf");
        // 无点 → AUTH-403 (settle 首段有 SettleFileReadGate 域闸: 持结算域任一点即读, 用无点角色验 403)
        assertThat(get(noneCookie, "/api/file/download?path=" + settlePath).getBody()).contains("AUTH-403");
        // 对应域点 (settle→bill.upload) 放行, 真拿回二进制
        seedRoleCarrier("business", "pm", List.of("act:bill.upload"));
        bizCookie = login(asUserWithRole("fx6_biz", "fx6_biz", "business"));
        ResponseEntity<byte[]> ok = getBytes(bizCookie, "/api/file/download?path=" + settlePath);
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        assertThat(ok.getBody()).isNotEmpty();
        // 域外点不串域: 持 bill.upload 下载 reim 件 → 拒
        assertThat(get(bizCookie, "/api/file/download?path=" + reimPath).getBody()).contains("AUTH-403");
        // 缺关联 (首段非六域) → 任一上传点兜底放行
        Path foreign = Path.of("target/test-uploads", "ghostdir", "260910", "deadbeefdead_外来件.txt");
        Files.createDirectories(foreign.getParent());
        Files.writeString(foreign, "GHOST");
        assertThat(get(bizCookie, "/api/file/download?path=ghostdir/260910/deadbeefdead_外来件.txt")
                .getBody()).contains("GHOST");
        // 无前缀 path (bizOf=null) 走同款兜底, 不得 NPE 500 (F12 回归)
        assertThat(get(bizCookie, "/api/file/download?path=bare.pdf").getBody()).contains("FILE-0001");
        assertThat(get(adminCookie, "/api/file/download?path=bare.pdf").getBody()).contains("FILE-0001");
        // admin 恒通
        assertThat(get(adminCookie, "/api/file/download?path=" + reimPath).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("F13: op-log 不带 from/to 也能分页 (wrapper 条件参数急切求值 NPE 回归)")
    void opLogPageWithoutDates() {
        assertThat(get(adminCookie, "/api/sys/op-log").getBody()).contains("\"code\":\"OK\"");
    }

    // ---------- 夹具 ----------

    /** 给角色 upsert 实例层载体 (base + 树点), 语义与 WriteGateIntegrationTest 同构 */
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

    private ResponseEntity<String> get(String cookie, String path) {
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(cookieHeader(cookie)), String.class);
    }

    private ResponseEntity<byte[]> getBytes(String cookie, String path) {
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(cookieHeader(cookie)), byte[].class);
    }

    /** admin 传一件换相对路径 (被下载物; 传这步本身走 admin 恒通) */
    private String uploadForPath(String biz, String fileName) {
        HttpHeaders part = new HttpHeaders();
        part.setContentType(MediaType.APPLICATION_PDF);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("biz", biz);
        form.add("file", new HttpEntity<>(new NamedBytes("FX6-BYTES".getBytes(), fileName), part));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.add(HttpHeaders.COOKIE, adminCookie);
        ResponseEntity<String> up = rest.exchange("/api/file/upload", HttpMethod.POST,
                new HttpEntity<>(form, headers), String.class);
        assertThat(up.getBody()).contains("\"code\":\"OK\"");
        return JsonPath.read(up.getBody(), "$.data.path");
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
