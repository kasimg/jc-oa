package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.web.BizException;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.kbfile.KbFileErrorCode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 公司资料树 S1 (任务计划 2026-12-16 切片1): 目录树垂直打穿 —— GET /api/kbfiletree 读键壳形状
 * + 三条写链 (POST /api/kbfile/dir-add · dir-rename · dir-remove)。真 PG + 真实 HTTP +
 * Session Cookie, MockMvc=0 (照 ExpTreeWriteChainTest + KbFileTestSupport 基建)。
 *
 * <p>钉计划 §3.1 目录部分: ✓1/✓2/✓3/✓6 + ✗1 (同层重名拒, 含 NULL 根库侧唯一)/✗2 (子树有文件
 * 拒删带数量, 零副作用)/✗3 (无 upload 点 HTTP 403)/✗6 (名空/超长)/✗7 目录变体 (id 不存在)/
 * ✗8 (parentId 不存在); supplier 读键整键不发 (✗5, 照 KbFileReadEndpointTest 先例)。
 * 写后返整树与读键 rows 逐字一致 (前端整键覆写, 照 ExpTree 先例)。S1 无文件写链,
 * files 恒空数组; ✗2 造数手工直插 kb_dir_file。桩用 上线探针* 命名, @AfterEach 物理摘行。</p>
 */
public class KbTreeWriteChainTest extends KbFileTestSupport {

    private static final String DIR_ADD = "/api/kbfile/dir-add";
    private static final String DIR_RENAME = "/api/kbfile/dir-rename";
    private static final String DIR_REMOVE = "/api/kbfile/dir-remove";
    private static final String READ_PATH = "/api/kbfiletree";

    private String adminCookie;
    private String bizCookie;
    private String staffCookie;
    private String supCookie;

    @BeforeEach
    void establishSessions() {
        cleanTables("kb_dir_file", "kb_dir");
        // business 载体补 act:kbfile.upload (照 KbFileWriteEndpointTest: 本类测写链行为不是
        // 权限矩阵, 给主角色补点, 收尾回撤)
        seedRoleCarrier("business", "act:kbfile.upload");
        adminCookie = asUserWithRole("kb_tree_admin", "公司资料树·管理员", "admin");
        bizCookie = asUserWithRole("kb_tree_biz", "公司资料树·商务", "business");
        staffCookie = asUserWithRole("kb_tree_staff", "公司资料树·无点", "kbtstaff");
        supCookie = asUserWithRole("kb_tree_sup", "公司资料树·供应商", "supplier");
    }

    @AfterEach
    void cleanProbeRows() {
        jdbc.update("delete from kb_dir_file where dir_id in (select id from kb_dir where name like '上线探针%')");
        jdbc.update("delete from kb_dir where name like '上线探针%'");
        jdbc.update("delete from sys_field_data where biz_id = (select id from sys_role where role_key = 'kbtstaff')");
        unseedRoleCarrier("business", "act:kbfile.upload");
        jdbc.update("delete from sys_user_role where role_id = (select id from sys_role where role_key = 'kbtstaff')");
        jdbc.update("delete from sys_role where role_key = 'kbtstaff'");
    }

    /** 读键壳形状 {rows, hiddenColumns} + 行四键 + supplier 整键不发 + 无点内部角色登录即可读 */
    @Test
    void readKeyServesShellShapeAndSupplierIsDenied() {
        String body = getAs(adminCookie, READ_PATH);
        assertThat(JsonPath.<Map<String, Object>>read(body, "$.data.hiddenColumns")).isNotNull();
        assertThat(JsonPath.<List<Object>>read(body, "$.data.rows")).isEmpty();
        // supplier 基线整键不发 (denyBases=[supplier], 照 kbfiles 同判据)
        assertThat(JsonPath.<Object>read(getAs(supCookie, READ_PATH), "$.data.rows")).isNull();
        // 无点内部角色 (kbtstaff) 登录即可读 (readRoles=["*"], 菜单外闸不拦数据读)
        assertThat(treeRows(staffCookie)).isEmpty();
        // 建一个目录再读: 行形状 id/parentId/name/files 四键, S1 files 恒空数组
        assertThat(code(postAs(adminCookie, DIR_ADD, Map.of("name", "上线探针制度")))).isEqualTo("OK");
        List<Map<String, Object>> rows = treeRows(adminCookie);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsKeys("id", "parentId", "name", "files");
        assertThat(rows.get(0).get("name")).isEqualTo("上线探针制度");
        assertThat(rows.get(0).get("parentId")).isNull();
        assertThat((List<?>) rows.get(0).get("files")).isEmpty();
        // id 走全局 JacksonConfig Long→字符串
        assertThat(rows.get(0).get("id")).isInstanceOf(String.class);
    }

    /** ✓1 ✓2: 根目录 + 子目录落库, 写后返整树与读键 rows 逐字一致; 持 upload 点的 business 可写 */
    @Test
    void dirAddRootAndChildLandInDbAndReturnWholeTreeSameAsReadKey() {
        String root = postAs(adminCookie, DIR_ADD, Map.of("name", "上线探针制度"));
        assertThat(code(root)).isEqualTo("OK");
        String rootId = JsonPath.read(root, "$.data[0].id");
        assertThat(jdbc.queryForObject("select count(*) from kb_dir where id = ?",
                Long.class, Long.parseLong(rootId))).isEqualTo(1);
        String child = postAs(adminCookie, DIR_ADD, Map.of("parentId", rootId, "name", "上线探针人事"));
        assertThat(code(child)).isEqualTo("OK");
        String childId = JsonPath.read(child, "$.data[1].id");
        assertThat(JsonPath.<String>read(child, "$.data[1].parentId")).isEqualTo(rootId);
        // 写后返整树 = 读键 rows 逐字一致 (前端整键覆写, 照 ExpTree 先例)
        assertThat(JsonPath.<List<Object>>read(child, "$.data")).isEqualTo(treeRows(adminCookie));
        // business (载体补 upload 点) 可写: 孙目录落库, 整树三行
        assertThat(code(postAs(bizCookie, DIR_ADD, Map.of("parentId", childId, "name", "上线探针考勤"))))
                .isEqualTo("OK");
        assertThat(treeRows(adminCookie)).hasSize(3);
    }

    /** ✓3: 改名后整树该行新名, 子目录 parentId 不变; 改回自身同名放行 (查重排除自身) */
    @Test
    void dirRenameUpdatesNameInWholeTreeAndKeepsParent() {
        String root = postAs(adminCookie, DIR_ADD, Map.of("name", "上线探针制度"));
        String rootId = JsonPath.read(root, "$.data[0].id");
        postAs(adminCookie, DIR_ADD, Map.of("parentId", rootId, "name", "上线探针人事"));
        String renamed = postAs(adminCookie, DIR_RENAME, Map.of("id", rootId, "name", "上线探针行政"));
        assertThat(code(renamed)).isEqualTo("OK");
        assertThat(JsonPath.<String>read(renamed, "$.data[0].name")).isEqualTo("上线探针行政");
        assertThat(JsonPath.<String>read(renamed, "$.data[1].parentId")).isEqualTo(rootId);
        assertThat(treeRows(adminCookie).get(0).get("name")).isEqualTo("上线探针行政");
        assertThat(code(postAs(adminCookie, DIR_RENAME, Map.of("id", rootId, "name", "上线探针行政"))))
                .isEqualTo("OK");
    }

    /** ✓6: 空目录子树 (根+子+孙) 连带物理删, 无关根目录不受影响; 写后整树与读键一致 */
    @Test
    void dirRemoveEmptySubtreePhysicallyDeletesWholeBranch() {
        String root = postAs(adminCookie, DIR_ADD, Map.of("name", "上线探针制度"));
        String rootId = JsonPath.read(root, "$.data[0].id");
        String child = postAs(adminCookie, DIR_ADD, Map.of("parentId", rootId, "name", "上线探针人事"));
        String childId = JsonPath.read(child, "$.data[1].id");
        postAs(adminCookie, DIR_ADD, Map.of("parentId", childId, "name", "上线探针考勤"));
        postAs(adminCookie, DIR_ADD, Map.of("name", "上线探针其他根"));
        assertThat(treeRows(adminCookie)).hasSize(4);
        String removed = postAs(adminCookie, DIR_REMOVE, Map.of("id", rootId));
        assertThat(code(removed)).isEqualTo("OK");
        // 子树三行物理摘 (非软删), 无关根目录留存
        assertThat(jdbc.queryForObject("select count(*) from kb_dir", Long.class)).isEqualTo(1);
        List<Map<String, Object>> rows = treeRows(adminCookie);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("name")).isEqualTo("上线探针其他根");
        assertThat(JsonPath.<List<Object>>read(removed, "$.data")).isEqualTo(rows);
    }

    /** ✗1: 根级/同层重名拒 KBF-0008, 跨层同名放行, 改名撞兄弟名拒; 拒写零副作用 */
    @Test
    void siblingDupRejectedAtRootAndChildLevel() {
        String root = postAs(adminCookie, DIR_ADD, Map.of("name", "上线探针制度"));
        String rootId = JsonPath.read(root, "$.data[0].id");
        postAs(adminCookie, DIR_ADD, Map.of("parentId", rootId, "name", "上线探针人事"));
        assertReject(DIR_ADD, Map.of("name", "上线探针制度"), "KBF-0008", "同级已存在同名目录");
        assertReject(DIR_ADD, Map.of("parentId", rootId, "name", "上线探针人事"),
                "KBF-0008", "同级已存在同名目录");
        // 跨层同名放行 (parent_id 自然树语义, 唯一索引按同层判组)
        String cross = postAs(adminCookie, DIR_ADD, Map.of("parentId", rootId, "name", "上线探针制度"));
        assertThat(code(cross)).isEqualTo("OK");
        String crossId = JsonPath.read(cross, "$.data[2].id");
        assertReject(DIR_RENAME, Map.of("id", crossId, "name", "上线探针人事"),
                "KBF-0008", "同级已存在同名目录");
        assertThat(treeRows(adminCookie)).hasSize(3);
    }

    /** ✗1 库侧兜底: COALESCE(parent_id,0) 唯一索引让 NULL 根同名也撞 (PG NULLS DISTINCT 陷阱)
     *  + DupKeyGuard 折码登记: 真 PG 撞库异常折 KBF-0008 同句, 不冒 SYS-500 */
    @Test
    void dbUniqueIndexDedupsNullRootAndGuardFoldsToKbf0008() {
        jdbc.update("insert into kb_dir (parent_id, name) values (null, '上线探针根')");
        assertThatThrownBy(() -> jdbc.update("insert into kb_dir (parent_id, name) values (null, '上线探针根')"))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_kb_dir_sibling");
        Long rootId = jdbc.queryForObject("select id from kb_dir where name = '上线探针根'", Long.class);
        jdbc.update("insert into kb_dir (parent_id, name) values (?, '上线探针子')", rootId);
        assertThatThrownBy(() -> jdbc.update("insert into kb_dir (parent_id, name) values (?, '上线探针子')", rootId))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_kb_dir_sibling");
        // 并发窗撞库侧唯一折同句人话 (单线程造不出真并发, 用真 PG 撞库异常直验约束名→业务码
        // 映射注册, 意图照 ExpTreeWriteChainTest.siblingDupUkAtDbFoldsToFriendlyErrorNot500 先例)
        assertThatThrownBy(() -> DupKeyGuard.guard(
                () -> jdbc.update("insert into kb_dir (parent_id, name) values (null, '上线探针根')"),
                KbFileErrorCode.DUP_UKS))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code()).isEqualTo("KBF-0008"));
    }

    /** ✗2: 子树内有 N 份文件拒删带数量, 零副作用; 软删文件不计入; 文件清掉后同一子树放行 */
    @Test
    void removeWithFilesInSubtreeRejectedWithCountAndZeroSideEffects() {
        String root = postAs(adminCookie, DIR_ADD, Map.of("name", "上线探针制度"));
        String rootId = JsonPath.read(root, "$.data[0].id");
        String child = postAs(adminCookie, DIR_ADD, Map.of("parentId", rootId, "name", "上线探针人事"));
        long childId = Long.parseLong(JsonPath.read(child, "$.data[1].id"));
        // S1 无文件写链, 手工直插造数 (文件挂子目录, 删根目录须闸住整棵子树)
        insertDirFile(childId, "上线探针文件A.pdf", "kbfile/202612/aaaaaaaaaaaa_a.pdf", false);
        insertDirFile(childId, "上线探针文件B.pdf", "kbfile/202612/bbbbbbbbbbbb_b.pdf", false);
        insertDirFile(childId, "上线探针软删件.pdf", "kbfile/202612/cccccccccccc_c.pdf", true);
        assertReject(DIR_REMOVE, Map.of("id", rootId), "KBF-0010", "目录下还有 2 份资料，不能删除");
        // 零副作用: 目录/文件一行不删
        assertThat(jdbc.queryForObject("select count(*) from kb_dir", Long.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from kb_dir_file", Long.class)).isEqualTo(3);
        // 文件摘掉后同一子树放行 (闸是真查库, 不是写死的编号表)
        jdbc.update("delete from kb_dir_file where dir_id = ?", childId);
        assertThat(code(postAs(adminCookie, DIR_REMOVE, Map.of("id", rootId)))).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from kb_dir", Long.class)).isZero();
    }

    /** ✗3: 无 kbfile.upload 点账号调三写端点 HTTP 403 (静态点闸), 零落库 */
    @Test
    void noUploadPointAccountGets403OnAllThreeWrites() {
        for (String path : List.of(DIR_ADD, DIR_RENAME, DIR_REMOVE)) {
            ResponseEntity<String> resp = exchange(staffCookie, HttpMethod.POST, path,
                    Map.of("name", "上线探针", "id", "1"));
            assertThat(resp.getStatusCode().value()).as(path).isEqualTo(403);
        }
        assertThat(jdbc.queryForObject("select count(*) from kb_dir", Long.class)).isZero();
    }

    /** ✗6 名空/超长 (add 与 rename 同句) + ✗8 parentId 不存在 + ✗7 目录变体 id 不存在; 零副作用 */
    @Test
    void nameValidationAndMissingRowsRejected() {
        assertReject(DIR_ADD, Map.of("name", "   "), "KBF-0006", "目录名称不能为空");
        assertReject(DIR_ADD, Map.of("name", "长".repeat(101)), "KBF-0007", "目录名称不能超过 100 字");
        String root = postAs(adminCookie, DIR_ADD, Map.of("name", "上线探针制度"));
        String rootId = JsonPath.read(root, "$.data[0].id");
        assertReject(DIR_RENAME, Map.of("id", rootId, "name", ""), "KBF-0006", "目录名称不能为空");
        assertReject(DIR_RENAME, Map.of("id", rootId, "name", "长".repeat(101)),
                "KBF-0007", "目录名称不能超过 100 字");
        assertReject(DIR_ADD, Map.of("parentId", "999999", "name", "上线探针"),
                "KBF-0009", "目录不存在或已删除");
        assertReject(DIR_RENAME, Map.of("id", "999999", "name", "上线探针"),
                "KBF-0009", "目录不存在或已删除");
        assertReject(DIR_REMOVE, Map.of("id", "999999"), "KBF-0009", "目录不存在或已删除");
        assertReject(DIR_REMOVE, Map.of("id", ""), "KBF-0009", "目录不存在或已删除");
        assertThat(treeRows(adminCookie)).hasSize(1);
    }

    // ---------- 夹具 ----------

    /** 带会话 POST (业务失败也恒 200, 断言交给 envelope code; 显式 cookie 免默认会话串号) */
    private String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = exchange(session, HttpMethod.POST, path, body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String getAs(String session, String path) {
        ResponseEntity<String> resp = exchange(session, HttpMethod.GET, path);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 读键 rows (整键不发 = null, 与 TestTableReader 同判) */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> treeRows(String session) {
        Object rows = JsonPath.parse(getAs(session, READ_PATH)).read("$.data.rows");
        return rows == null ? null : (List<Map<String, Object>>) rows;
    }

    private void assertReject(String path, Object body, String expected, String message) {
        String json = postAs(adminCookie, path, body);
        assertThat(code(json)).as("code 应为 %s, 实际=%s", expected, json).isEqualTo(expected);
        assertThat(JsonPath.<String>read(json, "$.message")).isEqualTo(message);
    }

    /** 直插目录文件行 (deleted=true 造软删件, 计数闸只认 live) */
    private void insertDirFile(long dirId, String name, String path, boolean deleted) {
        jdbc.update("""
                insert into kb_dir_file (dir_id, name, path, size, type, deleted)
                values (?, ?, ?, 10, 'application/pdf', ?)
                """, dirId, name, path, deleted);
    }
}