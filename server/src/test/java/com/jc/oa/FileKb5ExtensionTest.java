package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
 * KB5 FileController 扩轨 HTTP 级测试 (任务计划 2026-10-19): ①上传按 biz 分闸 —— biz=kbfile
 * 精判 act:kbfile.upload (无点 403 / 有点成功 / 旧六域点不解锁 kbfile 域), 旧六域任一命中照旧;
 * ②GET /api/file/preview inline 预览 —— 同 download 归属闸, 差异仅 ContentDisposition;
 * ③归属闸扩 kbfile 域 —— kbfile 首段文件登录即可读 (Q6 全员可读), download/preview 双端点同闸。
 * 静态七点并集的 policy 格钉在 WriteGatePolicyTest / PermissionGoldenMatrixTest。
 */
public class FileKb5ExtensionTest extends OaIntegrationTest {

    private static final String PASSWORD = "Kb5Ext123";
    private static final byte[] BYTES = "KB5-PREVIEW-BYTES".getBytes(StandardCharsets.UTF_8);

    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private String adminCookie;
    private String bizCookie;

    @BeforeEach
    void establishSessions() {
        adminCookie = login(asUserWithRole("kb5_admin", "KB5·管理员", "admin"));
        // biz 账号挂自建无点角色 (照 KbFileTestSupport 的 kbwstaff 先例): Sysadmin 系底座会往共享
        // 临时库灌 auth.sql, business 载体自此恒有六域点, 「无点」前提只能靠与库态解耦的自建角色
        bizCookie = login(asUserWithRole("kb5_biz", "KB5·商务", "kb5staff"));
    }

    @AfterEach
    void unseedCarrier() {
        // kb5staff 载体只在本类补点/换点 (回撤惯例同构, 幂等); 两枚同清 —— 换点用例中断残留不污染「无点」前提
        jdbc.update("""
                update sys_field_data set data = jsonb_set(data, '{points}',
                    coalesce((select jsonb_agg(p) from jsonb_array_elements(data->'points') p
                        where p <> to_jsonb(?::text) and p <> to_jsonb(?::text)), '[]'::jsonb))
                where biz_object = 'sysadmin.role' and biz_id =
                  (select id from sys_role where role_key = 'kb5staff')
                  and jsonb_typeof(data->'points') = 'array'
                """, "act:kbfile.upload", "act:bill.upload");
    }

    @Test
    @DisplayName("KB5 分闸: biz=kbfile 无点 403, 补 kbfile.upload 后成功, 点集落 kbfile/ 目录")
    void kbfileUploadGatedByKbfilePoint() {
        // 无点 (kb5staff 自建角色零载体): 静态闸与方法内闸双拦, 403 + AUTH-403
        ResponseEntity<String> denied = upload(bizCookie, "kbfile", "KB5无点件.pdf");
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getBody()).contains("AUTH-403");

        // 补 act:kbfile.upload (树点 can 形态) → 放行, 路径落 kbfile/ 目录
        seedCarrierPoint("act:kbfile.upload");
        bizCookie = login(asUserWithRole("kb5_biz", "KB5·商务", "kb5staff"));
        ResponseEntity<String> okResp = upload(bizCookie, "kbfile", "KB5带点件.pdf");
        assertThat(okResp.getStatusCode().value()).isEqualTo(200);
        assertThat(okResp.getBody()).contains("\"code\":\"OK\"").contains("kbfile/");
        // admin 基线恒通 (静态闸 bases=admin)
        assertThat(upload(adminCookie, "kbfile", "KB5管理员件.pdf").getBody()).contains("\"code\":\"OK\"");
    }

    @Test
    @DisplayName("KB5 分闸两向: 旧六域点不串 kbfile 域, kbfile 点不串旧六域 (方法内精判)")
    void uploadPointsDoNotCrossDomains() {
        // biz 持六域点 (bill.upload): 往 settle 传照旧放行, 往 kbfile 传被方法内闸拒
        seedCarrierPoint("act:bill.upload");
        bizCookie = login(asUserWithRole("kb5_biz", "KB5·商务", "kb5staff"));
        assertThat(upload(bizCookie, "settle", "KB5旧域照旧.pdf").getBody()).contains("\"code\":\"OK\"");
        // 静态闸过 (bill.upload ∈ 七点并集), 方法内闸拒: 业务异常恒 HTTP 200 + AUTH-403 信封
        // (照 FileController.download 归属闸/KB4 删别人先例, 静态闸拒才是真 403)
        ResponseEntity<String> cross = upload(bizCookie, "kbfile", "KB5串域拒.pdf");
        assertThat(cross.getStatusCode().value()).isEqualTo(200);
        assertThat(cross.getBody()).contains("AUTH-403");

        // 换 kbfile 点: 往 kbfile 传放行, 往 settle 传被拒 (方法内闸双向精判)
        swapCarrierPoint("act:bill.upload", "act:kbfile.upload");
        bizCookie = login(asUserWithRole("kb5_biz", "KB5·商务", "kb5staff"));
        assertThat(upload(bizCookie, "kbfile", "KB5带点件.pdf").getBody()).contains("\"code\":\"OK\"");
        ResponseEntity<String> reverse = upload(bizCookie, "settle", "KB5反向串域拒.pdf");
        assertThat(reverse.getStatusCode().value()).isEqualTo(200);
        assertThat(reverse.getBody()).contains("AUTH-403");
    }

    @Test
    @DisplayName("KB5 preview: kbfile 件 inline 回原字节 + 非 kbfile 域照旧归属闸 (无点 403)")
    void previewServesInlineWithSameOwnershipGate() {
        String kbPath = uploadForPath(adminCookie, "kbfile", "KB5预览件.pdf");
        // 登录即可读 (Q6 全员可读, 无点 business 直取), inline 头 + 原字节
        ResponseEntity<byte[]> inlineResp = preview(bizCookie, kbPath);
        assertThat(inlineResp.getStatusCode().value()).isEqualTo(200);
        assertThat(inlineResp.getBody()).isEqualTo(BYTES);
        assertThat(inlineResp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains("inline").doesNotContain("attachment");
        // 未登录仍 401 (anyRequest.authenticated 不因「登录即可读」放开匿名)
        assertThat(preview(null, kbPath).getStatusCode().value()).isEqualTo(401);
        // 形状不符/缺文件 FILE-0001 与 download 同闸
        assertThat(codeOf(preview(bizCookie, "kbfile/202610/deadbeefdead_missing.pdf"))).isEqualTo("FILE-0001");
        // 旧六域 preview 无点也走该域点闸 (判法与 download 同一归属闸)
        String settlePath = uploadForPath(adminCookie, "settle", "KB5旧域预览.pdf");
        assertThat(bodyOf(preview(bizCookie, settlePath))).contains("AUTH-403");
    }

    @Test
    @DisplayName("KB5 preview 旧域有点照旧 + 归属闸扩域 download: kbfile 件登录即可读, 旧域闸零变化")
    void previewAndDownloadOwnershipGate() {
        // 旧六域有点: settle 件凭 bill.upload 命中六点任一 → preview inline 可读 (不放松也不收紧)
        seedCarrierPoint("act:bill.upload");
        bizCookie = login(asUserWithRole("kb5_biz", "KB5·商务", "kb5staff"));
        String settlePath = uploadForPath(adminCookie, "settle", "KB5旧域预览.pdf");
        ResponseEntity<byte[]> settlePreview = preview(bizCookie, settlePath);
        assertThat(settlePreview.getStatusCode().value()).isEqualTo(200);
        assertThat(settlePreview.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).contains("inline");
        // download 同闸: kbfile 件登录即可读 (Q6), settle 件换 kbfile 点被拒 (旧域判法零变化)
        swapCarrierPoint("act:bill.upload", "act:kbfile.upload");
        bizCookie = login(asUserWithRole("kb5_biz", "KB5·商务", "kb5staff"));
        String kbPath = uploadForPath(adminCookie, "kbfile", "KB5下载件.pdf");
        ResponseEntity<byte[]> down = download(bizCookie, kbPath);
        assertThat(down.getStatusCode().value()).isEqualTo(200);
        assertThat(down.getBody()).isEqualTo(BYTES);
        assertThat(down.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains("attachment").doesNotContain("inline");
        String settlePath2 = uploadForPath(adminCookie, "settle", "KB5旧域下载.pdf");
        assertThat(bodyOf(download(bizCookie, settlePath2))).contains("AUTH-403");
    }

    @Test
    @DisplayName("KB5 归属闸扩域: kbfile 件 download 登录即可读 (与 preview 同闸), 旧域闸零变化")
    void downloadOwnershipGateExtendsToKbfile() {
        String kbPath = uploadForPath(adminCookie, "kbfile", "KB5下载件.pdf");
        ResponseEntity<byte[]> down = download(bizCookie, kbPath);
        assertThat(down.getStatusCode().value()).isEqualTo(200);
        assertThat(down.getBody()).isEqualTo(BYTES);
        // download 仍是 attachment (KB5 不改既有下载行为)
        assertThat(down.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains("attachment").doesNotContain("inline");
        // 旧域 settle 件无点仍拒 (归属闸六域判法零变化)
        String settlePath = uploadForPath(adminCookie, "settle", "KB5旧域下载.pdf");
        assertThat(bodyOf(download(bizCookie, settlePath))).contains("AUTH-403");
    }

    // ---------- 夹具 ----------

    /** 给 kb5staff 角色载体追加一枚树点 (照 KbFileTestSupport.seedRoleCarrier 同构, 尾插不去重) */
    private void seedCarrierPoint(String act) {
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id,
                    jsonb_build_object('base',
                        coalesce((select d.data->>'base' from sys_field_data d
                            where d.biz_object = 'sysadmin.role' and d.biz_id = r.id), 'business'),
                        'points',
                        coalesce((select d.data->'points' from sys_field_data d
                            where d.biz_object = 'sysadmin.role' and d.biz_id = r.id), '[]'::jsonb)
                            || to_jsonb(?::text))
                from sys_role r where r.role_key = 'kb5staff'
                on conflict (biz_object, biz_id) do update set data = excluded.data, deleted = false
                """, act);
    }

    /** 载体点换枚 (滤掉一枚尾插一枚), 测试内换点续测用 */
    private void swapCarrierPoint(String from, String to) {
        jdbc.update("""
                update sys_field_data set data = jsonb_set(data, '{points}',
                    coalesce((select jsonb_agg(p) from jsonb_array_elements(data->'points') p
                        where p <> to_jsonb(?::text)), '[]'::jsonb)
                    || to_jsonb(?::text))
                where biz_object = 'sysadmin.role' and biz_id =
                  (select id from sys_role where role_key = 'kb5staff')
                  and jsonb_typeof(data->'points') = 'array'
                """, from, to);
    }

    private String asUserWithRole(String username, String nickname, String roleKey) {
        var ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode(PASSWORD));
        } else {
            jdbc.update("update sys_user set password = ? where id = ?",
                    passwordEncoder.encode(PASSWORD), ids.get(0));
        }
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        List<Long> rids = jdbc.queryForList("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long roleId = rids.isEmpty()
                // 自建无点角色 (照 KbFileTestSupport 先例): 不踩共享库被 Sysadmin 系 seed 灌过的预置角色
                ? jdbc.queryForObject("""
                        insert into sys_role (name, role_key, order_num, data_scope, status, is_preset)
                        values ('KB5·无点角色', ?, 999, 1, 0, false) returning id
                        """, Long.class, roleKey)
                : rids.get(0);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?) "
                + "on conflict (user_id, role_id) do nothing", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, PASSWORD);
    }

    private ResponseEntity<String> upload(String cookie, String biz, String fileName) {
        HttpHeaders part = new HttpHeaders();
        part.setContentType(MediaType.APPLICATION_PDF);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("biz", biz);
        form.add("file", new HttpEntity<>(new NamedBytes(BYTES, fileName), part));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.add(HttpHeaders.COOKIE, cookie);
        return rest.exchange("/api/file/upload", HttpMethod.POST, new HttpEntity<>(form, headers), String.class);
    }

    /** admin 传一件换相对路径 (被读物; admin 静态闸恒通) */
    private String uploadForPath(String cookie, String biz, String fileName) {
        ResponseEntity<String> up = upload(cookie, biz, fileName);
        assertThat(up.getBody()).contains("\"code\":\"OK\"");
        return JsonPath.read(up.getBody(), "$.data.path");
    }

    /** 传 URI 而非 String: 免 TestRestTemplate 对已编码 % 二次编码 (KB3 同款) */
    private ResponseEntity<byte[]> preview(String cookie, String path) {
        return getBytes("/api/file/preview?path=" + enc(path), cookie);
    }

    private ResponseEntity<byte[]> download(String cookie, String path) {
        return getBytes("/api/file/download?path=" + enc(path), cookie);
    }

    private ResponseEntity<byte[]> getBytes(String uri, String cookie) {
        HttpHeaders headers = new HttpHeaders();
        if (cookie != null) {
            headers.add(HttpHeaders.COOKIE, cookie);
        }
        return rest.exchange(URI.create(uri), HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
    }

    private static String enc(String path) {
        return URLEncoder.encode(path, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** 读失败是 envelope、成功是二进制 —— 无 code 键返空串让断言先红在状态码上 (FileStoreTest 同款) */
    private static String codeOf(ResponseEntity<byte[]> resp) {
        String body = bodyOf(resp);
        return body.contains("\"code\"") ? JsonPath.parse(body).read("$.code", String.class) : "";
    }

    private static String bodyOf(ResponseEntity<byte[]> resp) {
        return resp.getBody() == null ? "" : new String(resp.getBody(), StandardCharsets.UTF_8);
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
