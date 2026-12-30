package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 公司资料树根目录密码 (2026-12-17 追加) 读视图/会话解锁链: 创建人设密码 → 创建人/admin 免密可见,
 * 他人 locked 且 files 空; 错密码 KBF-0020 / 正确密码解锁本会话 (换会话仍锁); 改密码自动回锁旧解锁;
 * 清除密码全员可见; 行带 createdBy/createdByName (目录+文件上传人名, 全员可读)。真 PG+HTTP+Cookie。
 */
public class KbTreePwdLockTest extends KbFileTestSupport {

    private static final String DIR_ADD = "/api/kbfile/dir-add";
    private static final String FILE_ADD = "/api/kbfile/tree-file-add";
    private static final String DIR_SET_PWD = "/api/kbfile/dir-set-pwd";
    private static final String DIR_CLEAR_PWD = "/api/kbfile/dir-clear-pwd";
    private static final String DIR_UNLOCK = "/api/kbfile/dir-unlock";
    private static final String READ = "/api/kbfiletree";
    private static final String PWD = "kbt-8042";
    private static final String REL = "kbfile/202610/aaaaaaaaaaaa_probe.pdf";
    private static final String BIZ_NAME = "公司资料树密码·商务";

    private String adminCookie;
    private String bizCookie;
    private String otherCookie;

    @BeforeEach
    void establish() {
        cleanTables("kb_dir_file", "kb_dir");
        seedRoleCarrier("business", "act:kbfile.upload");
        adminCookie = asUserWithRole("kbtp_admin", "公司资料树密码·管理员", "admin");
        bizCookie = asUserWithRole("kbtp_biz", BIZ_NAME, "business");
        otherCookie = asUserWithRole("kbtp_other", "公司资料树密码·无点", "kbtpother");
        asUserWithRole("kbtp_biz2", "公司资料树密码·商务二", "business");
    }

    @AfterEach
    void cleanup() {
        jdbc.update("delete from kb_dir_file where dir_id in (select id from kb_dir where name like '上线探针%')");
        jdbc.update("delete from kb_dir where name like '上线探针%'");
        jdbc.update("delete from sys_field_data where biz_id = (select id from sys_role where role_key = 'kbtpother')");
        unseedRoleCarrier("business", "act:kbfile.upload");
        jdbc.update("delete from sys_user_role where role_id = (select id from sys_role where role_key = 'kbtpother')");
        jdbc.update("delete from sys_role where role_key = 'kbtpother'");
    }

    /** 创建人设密码: 创建人/admin 免密可见; 他人结构可见但锁态 files 空; 行带创建人/上传人姓名 */
    @Test
    void creatorSetsPasswordAndViewFlagsPerViewer() {
        String rootId = createDir(bizCookie, "上线探针制度", null);
        String subId = createDir(bizCookie, "上线探针人事", rootId);
        addFile(bizCookie, subId);
        assertThat(code(postAs(bizCookie, DIR_SET_PWD, Map.of("id", rootId, "password", PWD)))).isEqualTo("OK");
        // 创建人: 行七键带新字段, 免密可见 files
        Map<String, Object> root = rowByName(bizCookie, "上线探针制度");
        assertThat(root.get("hasPassword")).isEqualTo(true);
        assertThat(root.get("locked")).isEqualTo(false);
        assertThat(root.get("createdByName")).isEqualTo(BIZ_NAME);
        Map<String, Object> sub = rowByName(bizCookie, "上线探针人事");
        assertThat(sub.get("locked")).isEqualTo(false);
        assertThat(sub.get("createdByName")).isEqualTo(BIZ_NAME);
        assertThat((List<?>) sub.get("files")).hasSize(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> file = ((List<Map<String, Object>>) sub.get("files")).get(0);
        assertThat(file.get("createdByName")).isEqualTo(BIZ_NAME);
        // 他人: 结构可见但 root/sub 均 locked、files 截断空; hasPassword 同值
        Map<String, Object> othSub = rowByName(otherCookie, "上线探针人事");
        assertThat(othSub.get("locked")).isEqualTo(true);
        assertThat(othSub.get("hasPassword")).isEqualTo(true);
        assertThat((List<?>) othSub.get("files")).isEmpty();
        assertThat(rowByName(otherCookie, "上线探针制度").get("locked")).isEqualTo(true);
        // admin: 免密可见
        Map<String, Object> admSub = rowByName(adminCookie, "上线探针人事");
        assertThat(admSub.get("locked")).isEqualTo(false);
        assertThat((List<?>) admSub.get("files")).hasSize(1);
    }

    /** 错密码 KBF-0020 保持锁; 正确密码解锁本会话 (子目录 id 上溯根亦可); 新会话仍锁 */
    @Test
    void wrongPasswordRejectedAndRightPasswordUnlocksSession() {
        String rootId = createDir(bizCookie, "上线探针制度", null);
        String subId = createDir(bizCookie, "上线探针人事", rootId);
        String otherRootId = createDir(bizCookie, "上线探针制度二", null);
        addFile(bizCookie, subId);
        assertThat(code(postAs(bizCookie, DIR_SET_PWD, Map.of("id", rootId, "password", PWD)))).isEqualTo("OK");
        assertThat(code(postAs(bizCookie, DIR_SET_PWD, Map.of("id", otherRootId, "password", PWD))))
                .isEqualTo("OK");
        assertThat(code(postAs(otherCookie, DIR_UNLOCK, Map.of("id", rootId, "password", "wrong-pass"))))
                .isEqualTo("KBF-0020");
        assertThat(rowByName(otherCookie, "上线探针人事").get("locked")).isEqualTo(true);
        String unlocked = postAs(otherCookie, DIR_UNLOCK, Map.of("id", subId, "password", PWD));
        assertThat(code(unlocked)).isEqualTo("OK");
        Map<String, Object> subView = firstByName(JsonPath.read(unlocked, "$.data"), "上线探针人事");
        assertThat(subView.get("locked")).isEqualTo(false);
        assertThat((List<?>) subView.get("files")).hasSize(1);
        // 解锁按根隔离: 另一个锁根仍锁
        assertThat(rowByName(otherCookie, "上线探针制度二").get("locked")).isEqualTo(true);
        // 同会话再 GET 仍解锁
        assertThat((List<?>) rowByName(otherCookie, "上线探针人事").get("files")).hasSize(1);
        // 新会话 (同账号重新登录) 仍锁: session 级解锁
        String fresh = login("kbtp_other");
        assertThat(rowByName(fresh, "上线探针人事").get("locked")).isEqualTo(true);
        assertThat((List<?>) rowByName(fresh, "上线探针人事").get("files")).isEmpty();
    }

    /** 盲审 P1: 解锁令牌绑定账号 —— 同会话以另一账号重登不继承他人的解锁态 */
    @Test
    void unlockNotCarriedOverToAnotherAccountInSameSession() {
        String rootId = createDir(bizCookie, "上线探针制度", null);
        addFile(bizCookie, rootId);
        assertThat(code(postAs(bizCookie, DIR_SET_PWD, Map.of("id", rootId, "password", PWD)))).isEqualTo("OK");
        assertThat(code(postAs(otherCookie, DIR_UNLOCK, Map.of("id", rootId, "password", PWD)))).isEqualTo("OK");
        assertThat(rowByName(otherCookie, "上线探针制度").get("locked")).isEqualTo(false);
        ResponseEntity<String> relogin = rest.exchange("/api/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("username", "kbtp_biz2", "password", PASSWORD), cookieHeader(otherCookie)),
                String.class);
        assertThat(code(relogin.getBody())).isEqualTo("OK");
        String sc = relogin.getHeaders().getFirst("Set-Cookie");
        String switched = sc != null ? sc.split(";", 2)[0] : otherCookie;
        assertThat(rowByName(switched, "上线探针制度").get("locked")).isEqualTo(true);
        assertThat((List<?>) rowByName(switched, "上线探针制度").get("files")).isEmpty();
    }

    /** 改密码自动回锁旧解锁 (哈希快照令牌失效); 旧密码拒新密码放行; 清除密码全员可见; 无密码 no-op */
    @Test
    void passwordChangeRelocksOldUnlockAndClearOpensToAll() {
        String rootId = createDir(bizCookie, "上线探针制度", null);
        addFile(bizCookie, rootId);
        assertThat(code(postAs(bizCookie, DIR_SET_PWD, Map.of("id", rootId, "password", PWD)))).isEqualTo("OK");
        assertThat(code(postAs(otherCookie, DIR_UNLOCK, Map.of("id", rootId, "password", PWD)))).isEqualTo("OK");
        assertThat(rowByName(otherCookie, "上线探针制度").get("locked")).isEqualTo(false);
        // 改密码 → 旧会话令牌与当前哈希不等自动回锁
        assertThat(code(postAs(bizCookie, DIR_SET_PWD, Map.of("id", rootId, "password", "new-pass-9"))))
                .isEqualTo("OK");
        Map<String, Object> relocked = rowByName(otherCookie, "上线探针制度");
        assertThat(relocked.get("locked")).isEqualTo(true);
        assertThat((List<?>) relocked.get("files")).isEmpty();
        assertThat(code(postAs(otherCookie, DIR_UNLOCK, Map.of("id", rootId, "password", PWD))))
                .isEqualTo("KBF-0020");
        assertThat(code(postAs(otherCookie, DIR_UNLOCK, Map.of("id", rootId, "password", "new-pass-9"))))
                .isEqualTo("OK");
        assertThat(rowByName(otherCookie, "上线探针制度").get("locked")).isEqualTo(false);
        // 清除密码 → 全员直接可见 hasPassword=false
        assertThat(code(postAs(bizCookie, DIR_CLEAR_PWD, Map.of("id", rootId)))).isEqualTo("OK");
        Map<String, Object> open = rowByName(otherCookie, "上线探针制度");
        assertThat(open.get("hasPassword")).isEqualTo(false);
        assertThat(open.get("locked")).isEqualTo(false);
        assertThat((List<?>) open.get("files")).hasSize(1);
        // 无密码目录 unlock no-op OK
        assertThat(code(postAs(otherCookie, DIR_UNLOCK, Map.of("id", rootId, "password", "whatever"))))
                .isEqualTo("OK");
    }

    // ---------- 夹具 ----------

    private String createDir(String cookie, String name, String parentId) {
        Map<String, Object> body = parentId == null
                ? Map.of("name", name) : Map.of("name", name, "parentId", parentId);
        String json = postAs(cookie, DIR_ADD, body);
        assertThat(code(json)).isEqualTo("OK");
        Object rows = JsonPath.read(json, "$.data");
        return String.valueOf(firstByName(rows, name).get("id"));
    }

    private void addFile(String cookie, String dirId) {
        String json = postAs(cookie, FILE_ADD, Map.of("dirId", dirId, "files", List.of(Map.of(
                "path", REL, "name", "上线探针件.pdf", "size", 7, "type", "application/pdf"))));
        assertThat(code(json)).isEqualTo("OK");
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

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> treeRows(String cookie) {
        Object rows = JsonPath.parse(getAs(cookie, READ)).read("$.data.rows");
        return rows == null ? List.of() : (List<Map<String, Object>>) rows;
    }

    private Map<String, Object> rowByName(String cookie, String name) {
        return firstByName(treeRows(cookie), name);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> firstByName(Object rows, String name) {
        return ((List<Map<String, Object>>) rows).stream()
                .filter(r -> name.equals(r.get("name"))).findFirst().orElseThrow();
    }
}