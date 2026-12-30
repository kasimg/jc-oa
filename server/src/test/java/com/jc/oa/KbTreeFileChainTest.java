package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

/**
 * 公司资料树 S2 (任务计划 2026-12-16 切片2): 文件链垂直打穿 —— POST /api/kbfile/tree-file-add
 * (登记) · tree-file-remove (双语义物理删) + 真实上传通道 POST /api/file/upload (biz=kbfile 复用)
 * + GET /api/file/download 归属闸。真 PG + 真实 HTTP + Session Cookie, MockMvc=0
 * (照 KbTreeWriteChainTest + KbFileTestSupport 基建; multipart 发法照 FileKb5ExtensionTest)。
 *
 * <p>钉计划 §3.1 文件部分: ✓4 (上传→登记 2 条→读键 files=2 + 落库 2 行) / ✓5 (登录员工
 * download attachment 二进制) / ✓7 (上传人本人无 deleteAny 点删自己, 行+盘双删) / ✓8 (admin
 * 删他人) / ✗4 (非上传人无点删他人 AUTH-403 零副作用) / ✗7 (dirId 不存在 KBF-0009) /
 * ✗3 文件变体 (无 upload 点 tree-file-add HTTP 403); 名超长 KBF-0012 / 空数组 KBF-0013 /
 * 元数据残缺 KBF-0014 (S2 小溢出登记码)。写后返整树与读键 rows 逐字一致 (照 S1)。
 * 桩用 上线探针* 命名, @AfterEach 物理摘行 + 盘文件清理。</p>
 */
public class KbTreeFileChainTest extends KbFileTestSupport {

    private static final String DIR_ADD = "/api/kbfile/dir-add";
    private static final String DIR_REMOVE = "/api/kbfile/dir-remove";
    private static final String FILE_ADD = "/api/kbfile/tree-file-add";
    private static final String FILE_REMOVE = "/api/kbfile/tree-file-remove";
    private static final String READ_PATH = "/api/kbfiletree";
    private static final byte[] BYTES_A = "KB-TREE-FILE-A".getBytes(StandardCharsets.UTF_8);
    private static final byte[] BYTES_B = "KB-TREE-FILE-BB".getBytes(StandardCharsets.UTF_8);

    private String adminCookie;
    private String bizCookie;
    private String staffCookie;
    /** 本例落盘文件相对路径 (上传通道真件), 收尾逐件摘盘 */
    private final List<String> diskPaths = new ArrayList<>();

    @BeforeEach
    void establishSessions() {
        cleanTables("kb_dir_file", "kb_dir");
        // business 载体补 act:kbfile.upload (照 KbTreeWriteChainTest: 测写链行为不是权限矩阵,
        // 给主角色补点, 收尾回撤); biz = 上传人本人, 无 deleteAny 点
        seedRoleCarrier("business", "act:kbfile.upload");
        adminCookie = asUserWithRole("kb_treef_admin", "公司资料树文件·管理员", "admin");
        bizCookie = asUserWithRole("kb_treef_biz", "公司资料树文件·商务", "business");
        staffCookie = asUserWithRole("kb_treef_staff", "公司资料树文件·无点", "kbtfstaff");
    }

    @AfterEach
    void cleanProbeRowsAndDisk() throws Exception {
        jdbc.update("delete from kb_dir_file where dir_id in (select id from kb_dir where name like '上线探针%')");
        jdbc.update("delete from kb_dir where name like '上线探针%'");
        for (String rel : diskPaths) {
            Files.deleteIfExists(Path.of("target/test-uploads").resolve(rel));
        }
        jdbc.update("delete from sys_field_data where biz_id = (select id from sys_role where role_key = 'kbtfstaff')");
        unseedRoleCarrier("business", "act:kbfile.upload");
        jdbc.update("delete from sys_user_role where role_id = (select id from sys_role where role_key = 'kbtfstaff')");
        jdbc.update("delete from sys_role where role_key = 'kbtfstaff'");
    }

    /** ✓4: 真实上传 2 件 → 登记 2 条元数据 → 落库 2 行 + 读键 files=2 行键齐; 目录删除闸真查联动 */
    @Test
    void uploadThenRegisterTwoFilesShowsInReadKeyAndDb() {
        String dirId = createDir(adminCookie, "上线探针制度");
        Map<String, Object> a = uploadMeta(bizCookie, "上线探针件A.pdf", BYTES_A);
        Map<String, Object> b = uploadMeta(bizCookie, "上线探针件B.pdf", BYTES_B);
        String added = postAs(bizCookie, FILE_ADD, Map.of("dirId", dirId, "files", List.of(a, b)));
        assertThat(code(added)).isEqualTo("OK");
        // 落库 2 行, created_by = 上传人 biz (审计自动填充)
        long dirPk = Long.parseLong(dirId);
        assertThat(jdbc.queryForObject("select count(*) from kb_dir_file where dir_id = ?",
                Long.class, dirPk)).isEqualTo(2);
        Long bizId = jdbc.queryForObject("select id from sys_user where username = 'kb_treef_biz'", Long.class);
        assertThat(jdbc.queryForObject("select count(*) from kb_dir_file where dir_id = ? and created_by = ?",
                Long.class, dirPk, bizId)).isEqualTo(2);
        // 读键该目录 files=2, 行七键齐 (id/name/path/size/type/createdBy/createdAt), id/size/createdBy 走字符串
        List<Map<String, Object>> rows = treeRows(adminCookie);
        assertThat(rows).hasSize(1);
        List<Map<String, Object>> files = JsonPath.read(added, "$.data[0].files");
        assertThat(files).hasSize(2);
        assertThat(files.get(0)).containsKeys("id", "name", "path", "size", "type", "createdBy", "createdAt");
        assertThat(files.get(0).get("name")).isEqualTo("上线探针件A.pdf");
        assertThat(files.get(1).get("name")).isEqualTo("上线探针件B.pdf");
        assertThat(files.get(0).get("path")).isEqualTo(a.get("path"));
        assertThat(files.get(0).get("size")).isEqualTo(String.valueOf(BYTES_A.length));
        assertThat(files.get(0).get("createdBy")).isEqualTo(String.valueOf(bizId));
        assertThat(files.get(0).get("id")).isInstanceOf(String.class);
        assertThat(JsonPath.<List<Object>>read(added, "$.data[0].files")).isEqualTo(rows.get(0).get("files"));
        // 写后返整树 = 读键 rows 逐字一致 (前端整键覆写, 照 S1)
        assertThat(JsonPath.<List<Object>>read(added, "$.data")).isEqualTo(rows);
        // 目录删除闸是真查库: 有文件拒删带数量 (S1 ✗2 与真文件链联动)
        assertReject(DIR_REMOVE, Map.of("id", dirId), "KBF-0010", "目录下还有 2 份资料，不能删除");
    }

    /** ✓5: 登录员工 (无任何点) download 树文件 → 200 二进制 attachment (孤儿 path 登录即可读) */
    @Test
    void loggedInStaffDownloadsTreeFileAsAttachment() {
        String dirId = createDir(adminCookie, "上线探针制度");
        Map<String, Object> a = uploadMeta(bizCookie, "上线探针下载件.pdf", BYTES_A);
        assertThat(code(postAs(bizCookie, FILE_ADD, Map.of("dirId", dirId, "files", List.of(a)))))
                .isEqualTo("OK");
        // staff (kbtfstaff 自建零载体角色) 无点: 树文件 path 查不到 kb_file 行 = 孤儿 path =
        // 登录即可读 (FileBizReadGate SPI 既定语义, 不受行级分配闸)
        ResponseEntity<byte[]> down = download(staffCookie, (String) a.get("path"));
        assertThat(down.getStatusCode().value()).isEqualTo(200);
        assertThat(down.getBody()).isEqualTo(BYTES_A);
        assertThat(down.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).contains("attachment");
    }

    /** ✓7: 上传人本人 (无 deleteAny 点) 删自己的文件 → 行物理删 + 盘删; 文件清后目录放行 */
    @Test
    void ownerRemovesOwnFileWithoutDeleteAnyRowAndDiskGone() {
        String dirId = createDir(adminCookie, "上线探针制度");
        Map<String, Object> a = uploadMeta(bizCookie, "上线探针自删件.pdf", BYTES_A);
        String added = postAs(bizCookie, FILE_ADD, Map.of("dirId", dirId, "files", List.of(a)));
        String fileId = JsonPath.read(added, "$.data[0].files[0].id");
        // biz 只补了 upload 点无 deleteAny: 双语义腿一 (created_by 比对) 放行
        String removed = postAs(bizCookie, FILE_REMOVE, Map.of("id", fileId));
        assertThat(code(removed)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from kb_dir_file where id = ?",
                Long.class, Long.parseLong(fileId))).isZero();
        assertThat(Files.exists(Path.of("target/test-uploads").resolve((String) a.get("path")))).isFalse();
        assertThat(JsonPath.<List<Object>>read(removed, "$.data")).isEqualTo(treeRows(adminCookie));
        assertThat((List<?>) treeRows(adminCookie).get(0).get("files")).isEmpty();
        // 文件摘掉后同一目录放行 (闸是真查库, 照 S1 ✗2 尾段)
        assertThat(code(postAs(adminCookie, DIR_REMOVE, Map.of("id", dirId)))).isEqualTo("OK");
    }

    /** ✓8: admin 删他人文件 → 成功 (deleteAny 基线恒真), 行+盘双删 */
    @Test
    void adminRemovesForeignFilePhysically() {
        String dirId = createDir(adminCookie, "上线探针制度");
        Map<String, Object> a = uploadMeta(bizCookie, "上线探针他删件.pdf", BYTES_A);
        String added = postAs(bizCookie, FILE_ADD, Map.of("dirId", dirId, "files", List.of(a)));
        String fileId = JsonPath.read(added, "$.data[0].files[0].id");
        String removed = postAs(adminCookie, FILE_REMOVE, Map.of("id", fileId));
        assertThat(code(removed)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from kb_dir_file where id = ?",
                Long.class, Long.parseLong(fileId))).isZero();
        assertThat(Files.exists(Path.of("target/test-uploads").resolve((String) a.get("path")))).isFalse();
        assertThat(JsonPath.<List<Object>>read(removed, "$.data")).isEqualTo(treeRows(adminCookie));
    }

    /** ✗4: 非上传人无 deleteAny 删他人 → AUTH-403 信封 (HTTP 恒 200), 行/盘零副作用 */
    @Test
    void foreignWithoutDeleteAnyGetsAuth403AndZeroSideEffects() {
        String dirId = createDir(adminCookie, "上线探针制度");
        Map<String, Object> a = uploadMeta(bizCookie, "上线探针越权件.pdf", BYTES_A);
        String added = postAs(bizCookie, FILE_ADD, Map.of("dirId", dirId, "files", List.of(a)));
        String fileId = JsonPath.read(added, "$.data[0].files[0].id");
        // staff (kbtfstaff 零载体) 非上传人且无点: 双语义都不满足 → AUTH-403 (方法内动态判)
        String denied = postAs(staffCookie, FILE_REMOVE, Map.of("id", fileId));
        assertThat(code(denied)).isEqualTo("AUTH-403");
        assertThat(jdbc.queryForObject("select count(*) from kb_dir_file where id = ?",
                Long.class, Long.parseLong(fileId))).isEqualTo(1);
        assertThat(Files.exists(Path.of("target/test-uploads").resolve((String) a.get("path")))).isTrue();
    }

    /** ✗7 dirId 不存在 + 名超长/空数组/残缺拒 + ✗3 文件变体静态 403 + 删除侧定位拒; 零副作用 */
    @Test
    void missingDirAndBadFileMetaRejectedWithZeroSideEffects() {
        Map<String, Object> meta = Map.of("path", "kbfile/202610/aaaaaaaaaaaa_probe.pdf",
                "name", "上线探针件.pdf", "size", 7, "type", "application/pdf");
        assertReject(FILE_ADD, Map.of("dirId", "999999", "files", List.of(meta)),
                "KBF-0009", "目录不存在或已删除");
        String dirId = createDir(adminCookie, "上线探针制度");
        assertReject(FILE_ADD, Map.of("dirId", dirId, "files", List.of()), "KBF-0013", "没有可上传的文件");
        assertReject(FILE_ADD, Map.of("dirId", dirId), "KBF-0013", "没有可上传的文件");
        Map<String, Object> longName = Map.of("path", meta.get("path"), "name", "长".repeat(256),
                "size", 7, "type", "application/pdf");
        assertReject(FILE_ADD, Map.of("dirId", dirId, "files", List.of(longName)),
                "KBF-0012", "文件名不能超过 255 字");
        Map<String, Object> blankPath = Map.of("path", " ", "name", "上线探针件.pdf",
                "size", 7, "type", "application/pdf");
        assertReject(FILE_ADD, Map.of("dirId", dirId, "files", List.of(blankPath)),
                "KBF-0014", "文件信息不完整，请重新上传");
        // ✗3 文件变体: 无 upload 点账号调 tree-file-add HTTP 403 (静态点闸, 零落库)
        assertThat(exchange(staffCookie, HttpMethod.POST, FILE_ADD,
                Map.of("dirId", dirId, "files", List.of(meta))).getStatusCode().value()).isEqualTo(403);
        // 删除侧: id 不存在/空 id/软删行一律折 KBF-0011 (白名单方向, live 行才认)
        assertReject(FILE_REMOVE, Map.of("id", "999999"), "KBF-0011", "文件不存在或已删除");
        assertReject(FILE_REMOVE, Map.of("id", ""), "KBF-0011", "文件不存在或已删除");
        jdbc.update("""
                insert into kb_dir_file (dir_id, name, path, size, type, deleted)
                values (?, '上线探针软删件.pdf', 'kbfile/202610/bbbbbbbbbbbb_soft.pdf', 7, 'application/pdf', true)
                """, Long.parseLong(dirId));
        Long softId = jdbc.queryForObject("select id from kb_dir_file where name = '上线探针软删件.pdf'", Long.class);
        assertReject(FILE_REMOVE, Map.of("id", String.valueOf(softId)), "KBF-0011", "文件不存在或已删除");
        // 软删行读键不发; 全部拒写零 live 行
        assertThat((List<?>) treeRows(adminCookie).get(0).get("files")).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from kb_dir_file where deleted = false", Long.class)).isZero();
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

    /** 建目录回 id (BeforeEach 清表保证 data[0] 即新目录) */
    private String createDir(String cookie, String name) {
        String body = postAs(cookie, DIR_ADD, Map.of("name", name));
        assertThat(code(body)).isEqualTo("OK");
        return JsonPath.read(body, "$.data[0].id");
    }

    /** 真实上传一件 (multipart biz=kbfile, 照 FileKb5ExtensionTest 发法), 回落盘元数据四键 */
    private Map<String, Object> uploadMeta(String cookie, String fileName, byte[] bytes) {
        HttpHeaders part = new HttpHeaders();
        part.setContentType(MediaType.APPLICATION_PDF);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("biz", "kbfile");
        form.add("file", new HttpEntity<>(new NamedBytes(bytes, fileName), part));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.add(HttpHeaders.COOKIE, cookie);
        ResponseEntity<String> up = rest.exchange("/api/file/upload", HttpMethod.POST,
                new HttpEntity<>(form, headers), String.class);
        assertThat(up.getStatusCode().value()).isEqualTo(200);
        assertThat(code(up.getBody())).isEqualTo("OK");
        String path = JsonPath.read(up.getBody(), "$.data.path");
        diskPaths.add(path);
        return Map.of("path", path, "name", JsonPath.read(up.getBody(), "$.data.name"),
                "size", JsonPath.read(up.getBody(), "$.data.size"),
                "type", JsonPath.read(up.getBody(), "$.data.type"));
    }

    /** 传 URI 而非 String: 免 TestRestTemplate 对已编码 % 二次编码 (FileKb5ExtensionTest 同款) */
    private ResponseEntity<byte[]> download(String cookie, String path) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, cookie);
        return rest.exchange(URI.create("/api/file/download?path="
                + URLEncoder.encode(path, StandardCharsets.UTF_8).replace("+", "%20")),
                HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
    }

    /** multipart file 部件须带文件名 (ByteArrayResource 默认无 filename, 照 FileKb5ExtensionTest) */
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