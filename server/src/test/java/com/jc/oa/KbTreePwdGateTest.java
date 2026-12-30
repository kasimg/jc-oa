package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 公司资料树根目录密码 (2026-12-17 追加) 闸链: 下载闸 (锁根子树文件他人 AUTH-403 解锁放行,
 * 创建人/admin 免密, 孤儿 path 语义不变); 密码管理权限 (创建人/admin, 有 upload 点非创建人拒 403)
 * 与规则 (仅根 KBF-0017 / 空 0018 / 长度 0019 / 不存在 0009 / supplier 403); 锁态 fileAdd/fileRemove
 * 拒 KBF-0021 而目录结构管理不受锁影响。真 PG+HTTP+Cookie。
 */
public class KbTreePwdGateTest extends KbFileTestSupport {

    private static final String DIR_ADD = "/api/kbfile/dir-add";
    private static final String DIR_RENAME = "/api/kbfile/dir-rename";
    private static final String DIR_REMOVE = "/api/kbfile/dir-remove";
    private static final String FILE_ADD = "/api/kbfile/tree-file-add";
    private static final String FILE_REMOVE = "/api/kbfile/tree-file-remove";
    private static final String DIR_SET_PWD = "/api/kbfile/dir-set-pwd";
    private static final String DIR_CLEAR_PWD = "/api/kbfile/dir-clear-pwd";
    private static final String DIR_UNLOCK = "/api/kbfile/dir-unlock";
    private static final String READ = "/api/kbfiletree";
    private static final String PWD = "kbt-8042";
    private static final String BIZ_NAME = "公司资料树密码·商务";

    private String adminCookie;
    private String bizCookie;
    private String biz2Cookie;
    private String otherCookie;
    private String supCookie;

    @BeforeEach
    void establish() {
        cleanTables("kb_dir_file", "kb_dir");
        seedRoleCarrier("business", "act:kbfile.upload");
        adminCookie = asUserWithRole("kbtg_admin", "公司资料树密码·管理员", "admin");
        bizCookie = asUserWithRole("kbtg_biz", BIZ_NAME, "business");
        biz2Cookie = asUserWithRole("kbtg_biz2", "公司资料树密码·商务二", "business");
        otherCookie = asUserWithRole("kbtg_other", "公司资料树密码·无点", "kbtgother");
        supCookie = asUserWithRole("kbtg_sup", "公司资料树密码·供应商", "supplier");
    }

    @AfterEach
    void cleanup() {
        jdbc.update("delete from kb_dir_file where dir_id in (select id from kb_dir where name like '上线探针%')");
        jdbc.update("delete from kb_dir where name like '上线探针%'");
        jdbc.update("delete from kb_file where title like '上线探针%'");
        jdbc.update("delete from sys_field_data where biz_id = (select id from sys_role where role_key = 'kbtgother')");
        unseedRoleCarrier("business", "act:kbfile.upload");
        jdbc.update("delete from sys_user_role where role_id = (select id from sys_role where role_key = 'kbtgother')");
        jdbc.update("delete from sys_role where role_key = 'kbtgother'");
    }

    /** ✓8 下载闸: 锁根子树文件他人未解锁 AUTH-403, 解锁/创建人/admin 放行; 孤儿 path 语义不变 */
    @Test
    void downloadGateBlocksLockedSubtreeFiles() {
        String rootId = createDir(bizCookie, "上线探针制度", null);
        String subId = createDir(bizCookie, "上线探针人事", rootId);
        String rel = plantDiskFile("aaaaaaaaaaaa_tree.pdf");
        addFile(bizCookie, subId, rel, "上线探针件.pdf");
        String orphanRel = plantDiskFile("bbbbbbbbbbbb_orphan.pdf");
        assertThat(code(postAs(bizCookie, DIR_SET_PWD, Map.of("id", rootId, "password", PWD)))).isEqualTo("OK");
        assertThat(code(download(otherCookie, rel).getBody())).isEqualTo("AUTH-403");
        assertThat(download(bizCookie, rel).getBody()).contains("KB-FAKE");
        assertThat(download(adminCookie, rel).getBody()).contains("KB-FAKE");
        assertThat(code(postAs(otherCookie, DIR_UNLOCK, Map.of("id", rootId, "password", PWD)))).isEqualTo("OK");
        assertThat(download(otherCookie, rel).getBody()).contains("KB-FAKE");
        assertThat(download(otherCookie, orphanRel).getBody()).contains("KB-FAKE");
    }

    /** 密码管理权限 (创建人/admin) 与规则 (仅根/空/长度/不存在/supplier) */
    @Test
    void passwordManagePermissionAndValidation() {
        String rootId = createDir(bizCookie, "上线探针制度", null);
        String subId = createDir(bizCookie, "上线探针人事", rootId);
        assertThat(code(postAs(biz2Cookie, DIR_SET_PWD, Map.of("id", rootId, "password", PWD))))
                .isEqualTo("AUTH-403");
        assertThat(code(postAs(otherCookie, DIR_CLEAR_PWD, Map.of("id", rootId)))).isEqualTo("AUTH-403");
        assertThat(code(postAs(adminCookie, DIR_SET_PWD, Map.of("id", rootId, "password", PWD)))).isEqualTo("OK");
        assertThat(code(postAs(adminCookie, DIR_SET_PWD, Map.of("id", rootId, "password", "admin-pass-2"))))
                .isEqualTo("OK");
        assertThat(code(postAs(adminCookie, DIR_CLEAR_PWD, Map.of("id", rootId)))).isEqualTo("OK");
        assertThat(code(postAs(bizCookie, DIR_SET_PWD, Map.of("id", subId, "password", PWD))))
                .isEqualTo("KBF-0017");
        assertThat(code(postAs(adminCookie, DIR_SET_PWD, Map.of("id", subId, "password", PWD))))
                .isEqualTo("KBF-0017");
        assertReject(DIR_SET_PWD, Map.of("id", rootId, "password", ""), "KBF-0018");
        assertReject(DIR_SET_PWD, Map.of("id", rootId, "password", "abc"), "KBF-0019");
        assertReject(DIR_SET_PWD, Map.of("id", rootId, "password", "x".repeat(21)), "KBF-0019");
        assertReject(DIR_SET_PWD, Map.of("id", "999999", "password", PWD), "KBF-0009");
        assertReject(DIR_CLEAR_PWD, Map.of("id", "999999"), "KBF-0009");
        assertReject(DIR_UNLOCK, Map.of("id", "999999", "password", PWD), "KBF-0009");
        assertThat(code(postAs(supCookie, DIR_UNLOCK, Map.of("id", rootId, "password", PWD))))
                .isEqualTo("AUTH-403");
    }

    /** ✗6 锁态文件操作拒 KBF-0021 (即便持 upload 点非创建人), 创建人免锁; 目录管理不受锁影响 */
    @Test
    void lockedSubtreeRejectsFileOpsButKeepsDirManagement() {
        String rootId = createDir(bizCookie, "上线探针制度", null);
        String subId = createDir(bizCookie, "上线探针人事", rootId);
        String rel = plantDiskFile("cccccccccccc_tree.pdf");
        addFile(bizCookie, subId, rel, "上线探针件.pdf");
        String fileId = firstFileId(subId);
        assertThat(code(postAs(bizCookie, DIR_SET_PWD, Map.of("id", rootId, "password", PWD)))).isEqualTo("OK");
        assertRejectAs(biz2Cookie, FILE_ADD, Map.of("dirId", subId, "files", List.of(Map.of(
                "path", rel, "name", "上线探针新件.pdf", "size", 7, "type", "application/pdf"))), "KBF-0021");
        assertRejectAs(biz2Cookie, FILE_REMOVE, Map.of("id", fileId), "KBF-0021");
        assertThat(code(postAs(bizCookie, FILE_REMOVE, Map.of("id", fileId)))).isEqualTo("OK");
        // 锁根空目录: 非豁免他人删目录亦拒 KBF-0021 (盲审 P2: 不再漏 KBF-0010 文件数量)
        assertRejectAs(biz2Cookie, DIR_REMOVE, Map.of("id", subId), "KBF-0021");
        assertThat(code(postAs(biz2Cookie, DIR_ADD, Map.of("name", "上线探针财务", "parentId", rootId))))
                .isEqualTo("OK");
        assertThat(code(postAs(biz2Cookie, DIR_RENAME, Map.of("id", rootId, "name", "上线探针制度改"))))
                .isEqualTo("OK");
    }

    /** 盲审 P0: 101 层深链仍上溯到根 (旧 100 跳上限会在第 101 层停在中途无密码节点绕过锁) */
    @Test
    void deepNestingOverOldStepCapStillLocked() {
        String rootId = createDir(bizCookie, "上线探针制度", null);
        assertThat(code(postAs(bizCookie, DIR_SET_PWD, Map.of("id", rootId, "password", PWD)))).isEqualTo("OK");
        Long bizId = jdbc.queryForObject("select id from sys_user where username = 'kbtg_biz'", Long.class);
        long parent = Long.parseLong(rootId);
        for (int i = 1; i <= 101; i++) {
            jdbc.update("insert into kb_dir (parent_id, name, created_by) values (?, ?, ?)",
                    parent, "上线探针层" + i, bizId);
            parent = jdbc.queryForObject("select id from kb_dir where name = ?", Long.class, "上线探针层" + i);
        }
        String deepId = String.valueOf(parent);
        Map<String, Object> deepRow = rowByName(biz2Cookie, "上线探针层101");
        assertThat(deepRow.get("hasPassword")).isEqualTo(true);
        assertThat(deepRow.get("locked")).isEqualTo(true);
        assertRejectAs(biz2Cookie, FILE_ADD, Map.of("dirId", deepId, "files", List.of(Map.of(
                "path", plantDiskFile("dddddddddddd_deep.pdf"), "name", "上线探针深件.pdf",
                "size", 7, "type", "application/pdf"))), "KBF-0021");
    }

    /** 盲审 P1: 用扁平 kbfile.save 造引用树文件 path 的影子行, 下载/预览仍被树锁拒 (树锁权威) */
    @Test
    void shadowKbFileRowCannotBypassTreeLock() {
        String rootId = createDir(bizCookie, "上线探针制度", null);
        String rel = plantDiskFile("eeeeeeeeeeee_tree.pdf");
        addFile(bizCookie, rootId, rel, "上线探针件.pdf");
        assertThat(code(postAs(bizCookie, DIR_SET_PWD, Map.of("id", rootId, "password", PWD)))).isEqualTo("OK");
        String save = postAs(biz2Cookie, "/api/kbfile/save", Map.of("title", "上线探针影子档",
                "cat", "制度定稿", "files", List.of(Map.of("path", rel, "name", "上线探针件.pdf",
                        "size", 7, "type", "application/pdf"))));
        assertThat(code(save)).isEqualTo("OK");
        assertThat(code(download(otherCookie, rel).getBody())).isEqualTo("AUTH-403");
        assertThat(code(download(supCookie, rel).getBody())).isEqualTo("AUTH-403");
        assertThat(code(postAs(otherCookie, DIR_UNLOCK, Map.of("id", rootId, "password", PWD)))).isEqualTo("OK");
        assertThat(download(otherCookie, rel).getBody()).contains("KB-FAKE");
    }

    // ---------- 夹具 ----------

    private String createDir(String cookie, String name, String parentId) {
        Map<String, Object> body = parentId == null
                ? Map.of("name", name) : Map.of("name", name, "parentId", parentId);
        String json = postAs(cookie, DIR_ADD, body);
        assertThat(code(json)).isEqualTo("OK");
        return String.valueOf(rowsByName(json, name).get("id"));
    }

    private void addFile(String cookie, String dirId, String rel, String name) {
        String json = postAs(cookie, FILE_ADD, Map.of("dirId", dirId, "files", List.of(Map.of(
                "path", rel, "name", name, "size", 7, "type", "application/pdf"))));
        assertThat(code(json)).isEqualTo("OK");
    }

    private String firstFileId(String dirId) {
        String body = getAs(adminCookie, READ);
        List<String> ids = JsonPath.read(body, "$.data.rows[?(@.id == '" + dirId + "')].files[*].id");
        return ids.get(0);
    }

    private String postAs(String cookie, String path, Object body) {
        ResponseEntity<String> resp = exchange(cookie, HttpMethod.POST, path, body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String getAs(String cookie, String path) {
        ResponseEntity<String> resp = exchange(cookie, HttpMethod.GET, path);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private void assertReject(String path, Map<String, Object> body, String expected) {
        assertRejectAs(adminCookie, path, body, expected);
    }

    private void assertRejectAs(String cookie, String path, Map<String, Object> body, String expected) {
        String json = postAs(cookie, path, body);
        assertThat(code(json)).as("code 应为 %s, 实际=%s", expected, json).isEqualTo(expected);
    }

    private ResponseEntity<String> download(String cookie, String rel) {
        String uri = "/api/file/download?path="
                + URLEncoder.encode(rel, StandardCharsets.UTF_8).replace("+", "%20");
        return rest.exchange(URI.create(uri), HttpMethod.GET, new HttpEntity<>(cookieHeader(cookie)),
                String.class);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> rowsByName(String json, String name) {
        List<Map<String, Object>> rows = JsonPath.read(json, "$.data");
        return rows.stream().filter(r -> name.equals(r.get("name"))).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> rowByName(String cookie, String name) {
        List<Map<String, Object>> rows = JsonPath.parse(getAs(cookie, READ)).read("$.data.rows");
        return rows.stream().filter(r -> name.equals(r.get("name"))).findFirst().orElseThrow();
    }
}