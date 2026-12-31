package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.system.mapper.SysUserMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 附件磁盘存储集成测试 (E5 上传/下载通道) —— 真 HTTP + multipart + Session Cookie, 禁 MockMvc。
 * 逐错误码覆盖: FILE-0001 (形状不合法/磁盘缺件) / FILE-0002 (空文件) / FILE-0003 (超上限)
 * / COMMON-0001 (biz 白名单外) / 未登录 401。各载体 (settle/reim/ar/contract/flow) 的 path 落库断言随各域写链用例走
 * (SettleBillFlowTest / ReimFlowTest / ArFlowTest / CustomerContractWriteTest / FlowLifecycleTest)。
 *
 * <p>落盘目录钉在基类 properties 的 {@code oa.upload-dir=target/test-uploads} (随 mvn clean 走,
 * 不脏工作区; 与全部集成测试共用同一 Spring 上下文)。
 *
 * <p>白名单六域: settle/reim/ar/contract/flow (L10)/supplier (L11); supplier 的 path 落
 * sup_file 列断言随 SupplierChangeTest 变更确认链走。
 *
 * <p>本类不再覆盖 multipart 属性, 与 OaIntegrationTest 共享同一 Spring 上下文; FILE-0003 用
 * 超过生产闸 (30MB, FX8) 一线的载荷触发, 其余用例的载荷都是几十字节不受影响。
 */
@Tag("data-safety")
public class FileStoreTest extends OaIntegrationTest {

    private static final String SMOKE_USER = "file_smoke";
    private static final String SMOKE_PASSWORD = "FileSmoke123";
    private static final byte[] BYTES = "PDF-FAKE-BYTES-for-E5-smoke".getBytes(StandardCharsets.UTF_8);
    private static final String STAMP_NAME = "结算单(盖章) 7月.pdf";
    private static final int OVERSIZE_BYTES = 30 * 1024 * 1024 + 1;

    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private SysUserMapper sysUserMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void login() {
        ensureUser(SMOKE_USER, "文件域冒烟账号", SMOKE_PASSWORD);
        // L14 起 /api/file/upload 挂六点 (任一命中), 本类测的是通道形状不是权限矩阵 —— 按批 3 既定
        // 夹具惯例给冒烟账号挂 admin (基线恒通); 权限格子见 WriteGateIntegrationTest/WriteGatePolicyTest
        grantAdminRole(SMOKE_USER);
        authSession(SMOKE_USER, SMOKE_PASSWORD);
    }

    @Test
    void uploadStoresFileAndDownloadReturnsSameBytes() {
        ResponseEntity<String> up = rest.exchange("/api/file/upload", HttpMethod.POST,
                multipart("settle", STAMP_NAME, MediaType.APPLICATION_PDF, BYTES), String.class);
        assertThat(up.getStatusCode().value()).isEqualTo(200);
        String body = up.getBody();
        assertThat(code(body)).isEqualTo("OK");
        assertThat(at(body, "$.data.size", Integer.class)).isEqualTo(BYTES.length);
        assertThat(at(body, "$.data.name", String.class)).isEqualTo(STAMP_NAME);
        assertThat(at(body, "$.data.type", String.class)).isEqualTo("application/pdf");
        String path = at(body, "$.data.path", String.class);
        // 相对路径形状 = biz/yyyymm/12hex_净化原名 (危险字符落 _ , 空格与中文保留)
        assertThat(path).matches("settle/\\d{6}/[0-9a-f]{12}_结算单\\(盖章\\) 7月\\.pdf");

        ResponseEntity<byte[]> down = download(path);
        assertThat(down.getStatusCode().value()).isEqualTo(200);
        assertThat(down.getBody()).isEqualTo(BYTES);
        assertThat(down.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
        // 下载名回用户视角原名: 磁盘名的 12hex 前缀不外泄, 非 ASCII 走 RFC 5987
        assertThat(down.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains("attachment").contains("filename*=UTF-8''");
    }

    @Test
    void downloadRejectsTraversalForeignShapeAndMissingFile() {
        assertThat(codeOf(download("../../application.yml"))).isEqualTo("FILE-0001");
        assertThat(codeOf(download("/etc/passwd"))).isEqualTo("FILE-0001");
        assertThat(codeOf(download("settle/202609/deadbeefdead_secret.txt"))).isEqualTo("FILE-0001");
        // 合法 biz 但从未落过该月目录: 同样 FILE-0001, 禁漏成 500
        assertThat(codeOf(download("ar/197001/deadbeefdead_secret.txt"))).isEqualTo("FILE-0001");
    }

    @Test
    void uploadGuardsUnknownBizAndEmptyFile() {
        // 名单外一律 FILE-0005: sup_file 是表名不是域 (域叫 supplier, 见下一条)
        assertThat(code(uploadResponse("sup_file", "license.pdf"))).isEqualTo("FILE-0005");
        assertThat(code(uploadResponse("../etc", "x.txt"))).isEqualTo("FILE-0005");
        assertThat(code(uploadResponse("contract", "empty.png", new byte[0])))
                .isEqualTo("FILE-0002");
    }

    @Test
    void uploadSupplierBizAccepted() {
        // L11: 供应商材料走 supplier 域 (白名单第 6 域), path 形状与五载体同规
        ResponseEntity<String> up = uploadResponse("supplier", "执照.pdf");
        assertThat(up.getStatusCode().value()).isEqualTo(200);
        assertThat(code(up)).isEqualTo("OK");
        assertThat(at(up.getBody(), "$.data.path", String.class))
                .matches("supplier/\\d{6}/[0-9a-f]{12}_执照\\.pdf");
    }

    @Test
    void uploadSupplierBizExtensionWhitelist() {
        // 乙4: biz=supplier 只收 pdf/jpg/jpeg/png (FILE-0006); 大小写不敏感、无扩展名同拒;
        // 其余五域不设限照旧 (行为不变的另一面也要钉住)
        assertThat(code(uploadResponse("supplier", "附件.TXT"))).isEqualTo("FILE-0006");
        assertThat(code(uploadResponse("supplier", "无扩展名"))).isEqualTo("FILE-0006");
        assertThat(code(uploadResponse("supplier", "执照.PDF"))).isEqualTo("OK");
        assertThat(code(uploadResponse("settle", "notes.txt"))).isEqualTo("OK");
    }

    @Test
    void uploadFlowBizRetired() {
        // V169 刀B: flow 上传桶随引擎退役出白名单 (历史 uploads/flow/ 附件下载走归属闸兜底, 不经此名单)
        ResponseEntity<String> up = uploadResponse("flow", "报价单.pdf");
        assertThat(code(up)).isEqualTo("FILE-0005");
    }

    @Test
    void oversizeUploadMapsToBusinessCode() {
        // 超限的唯一出口在 GlobalExceptionHandler: 200 + envelope, 不是 500 也不是连接被掐
        ResponseEntity<String> up = uploadResponse("reim", "big.pdf", new byte[OVERSIZE_BYTES]);
        assertThat(up.getStatusCode().value()).isEqualTo(200);
        assertThat(code(up)).isEqualTo("FILE-0003");
    }

    @Test
    void fileEndpointsRequireSession() {
        cookie = null;
        assertThat(rest.exchange("/api/file/upload", HttpMethod.POST,
                multipart("settle", "x.txt", MediaType.TEXT_PLAIN, BYTES), String.class)
                .getStatusCode().value()).isEqualTo(401);
        assertThat(download("settle/202609/deadbeefdead_x.txt").getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void nineDomainUploadPolicyRejectsDangerousAndNoExtAndAllowsWideWhitelist() {
        List<String> nineDomains = List.of("settle", "reim", "ar", "contract", "kbfile",
                "demand", "inquiry");
        // 9 域默认宽白名单覆盖文档/图片/压缩包/音视频/VI 设计源文件
        for (String biz : nineDomains) {
            assertThat(code(uploadResponse(biz, "report.docx"))).isEqualTo("OK");
            assertThat(code(uploadResponse(biz, "design.ai"))).isEqualTo("OK");
            assertThat(code(uploadResponse(biz, "mock.psd"))).isEqualTo("OK");
            assertThat(code(uploadResponse(biz, "无扩展名"))).isEqualTo("FILE-0006");
            assertThat(code(uploadResponse(biz, "evil.html"))).isEqualTo("FILE-0006");
            assertThat(code(uploadResponse(biz, "icon.SVG"))).isEqualTo("FILE-0006");
            assertThat(code(uploadResponse(biz, "run.sh"))).isEqualTo("FILE-0006");
            assertThat(code(uploadResponse(biz, "unknown.xyz"))).isEqualTo("FILE-0006");
        }
        // approval / report 专口同规则
        assertThat(code(uploadSpecial("/api/file/upload-approval", "drawing.dwg", cookie))).isEqualTo("OK");
        assertThat(code(uploadSpecial("/api/file/upload-approval", "无扩展名", cookie))).isEqualTo("FILE-0006");
        assertThat(code(uploadSpecial("/api/file/upload-approval", "xss.html", cookie))).isEqualTo("FILE-0006");
        assertThat(code(uploadSpecial("/api/file/upload-approval", "xss.svg", cookie))).isEqualTo("FILE-0006");
        assertThat(code(uploadSpecial("/api/file/upload-report", "poster.eps", cookie))).isEqualTo("OK");
        assertThat(code(uploadSpecial("/api/file/upload-report", "script.js", cookie))).isEqualTo("FILE-0006");
        assertThat(code(uploadSpecial("/api/file/upload-report", "bin.exe", cookie))).isEqualTo("FILE-0006");
        // 人事域保持既有窄白名单不变 (FILE-0007)
        assertThat(code(uploadResponse("personnel", "resume.pdf"))).isEqualTo("OK");
        assertThat(code(uploadResponse("personnel", "notes.txt"))).isEqualTo("FILE-0007");
        assertThat(code(uploadResponse("personnel", "design.ai"))).isEqualTo("FILE-0007");
    }

    @Test
    void uploadPersistsOwnerRowInSysFileUploadOwner() {
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, SMOKE_USER);
        assertOwnerRow(at(uploadResponse("settle", "owner-check.pdf").getBody(), "$.data.path", String.class),
                "settle", userId);
        assertOwnerRow(at(uploadSpecial("/api/file/upload-approval", "owner-appr.pdf", cookie).getBody(),
                "$.data.path", String.class), "approval", userId);
        assertOwnerRow(at(uploadSpecial("/api/file/upload-report", "owner-rpt.pdf", cookie).getBody(),
                "$.data.path", String.class), "report", userId);
    }

    @Test
    void portalSessionCannotUploadApprovalOrReportButInternalEmployeeCan() {
        String empCookie = loginAsRole("file_emp_user", "普通员工", "employee", "file_emp_role");
        assertThat(code(uploadSpecial("/api/file/upload-approval", "emp-ok.pdf", empCookie))).isEqualTo("OK");
        assertThat(code(uploadSpecial("/api/file/upload-report", "emp-ok.pdf", empCookie))).isEqualTo("OK");
        String portalCookie = loginAsRole("file_sup_portal", "门户供应商", "supplier", "file_sup_role");
        assertThat(code(uploadSpecial("/api/file/upload-approval", "sup-deny.pdf", portalCookie))).isEqualTo("AUTH-403");
        assertThat(code(uploadSpecial("/api/file/upload-report", "sup-deny.pdf", portalCookie))).isEqualTo("AUTH-403");
    }

    private void assertOwnerRow(String relPath, String expectedBiz, Long expectedUploaderId) {
        var rows = jdbc.queryForList(
                "select biz, uploader_id from sys_file_upload_owner where rel_path = ?", relPath);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("biz")).isEqualTo(expectedBiz);
        assertThat(((Number) rows.get(0).get("uploader_id")).longValue()).isEqualTo(expectedUploaderId);
    }

    private String loginAsRole(String username, String nickname, String base, String roleKey) {
        ensureUser(username, nickname, SMOKE_PASSWORD);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        List<Long> rids = jdbc.queryForList("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long roleId = rids.isEmpty()
                ? jdbc.queryForObject("insert into sys_role (name, role_key, order_num, data_scope, status,"
                        + " is_preset) values (?, ?, 998, 1, 0, false) returning id", Long.class, nickname + "角色", roleKey)
                : rids.get(0);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) values ('sysadmin.role', ?, cast(? as jsonb))"
                + " on conflict (biz_object, biz_id) do update set data = excluded.data, deleted = false",
                roleId, "{\"base\":\"" + base + "\",\"points\":[]}");
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?) on conflict do nothing", userId, roleId);
        return loginSession(username, SMOKE_PASSWORD);
    }

    private ResponseEntity<String> uploadSpecial(String uri, String fileName, String sessionCookie) {
        HttpHeaders part = new HttpHeaders();
        part.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new HttpEntity<>(new NamedBytes(BYTES, fileName), part));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (sessionCookie != null) {
            headers.set(HttpHeaders.COOKIE, sessionCookie);
        }
        return rest.exchange(uri, HttpMethod.POST, new HttpEntity<>(form, headers), String.class);
    }

    private ResponseEntity<String> uploadResponse(String biz, String fileName) {
        return uploadResponse(biz, fileName, BYTES);
    }

    private ResponseEntity<String> uploadResponse(String biz, String fileName, byte[] bytes) {
        return rest.exchange("/api/file/upload", HttpMethod.POST,
                multipart(biz, fileName, MediaType.APPLICATION_OCTET_STREAM, bytes), String.class);
    }

    private HttpEntity<MultiValueMap<String, Object>> multipart(String biz, String fileName,
            MediaType type, byte[] bytes) {
        HttpHeaders part = new HttpHeaders();
        part.setContentType(type);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("biz", biz);
        form.add("file", new HttpEntity<>(new NamedBytes(bytes, fileName), part));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (cookie != null) {
            headers.set(HttpHeaders.COOKIE, cookie);
        }
        return new HttpEntity<>(form, headers);
    }

    private ResponseEntity<byte[]> download(String path) {
        HttpHeaders headers = new HttpHeaders();
        if (cookie != null) {
            headers.set(HttpHeaders.COOKIE, cookie);
        }
        URI uri = URI.create("/api/file/download?path="
                + URLEncoder.encode(path, StandardCharsets.UTF_8).replace("+", "%20"));
        return rest.exchange(uri, HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
    }

    private static String code(ResponseEntity<String> resp) { return code(resp.getBody()); }
    private static <T> T at(String body, String path, Class<T> type) { return JsonPath.parse(body).read(path, type); }

    private static String codeOf(ResponseEntity<byte[]> resp) {
        String body = resp.getBody() == null ? "" : new String(resp.getBody(), StandardCharsets.UTF_8);
        return body.contains("\"code\"") ? code(body) : "";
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
