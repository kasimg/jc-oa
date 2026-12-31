package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

/** /api/file/preview 统一预览 (§3 B1–B7): 原生 pdf/图片 inline 原字节; Office 懒转 PDF 缓存 preview-cache/<sha256>.pdf;
 * 缺 soffice / 失败 / 超时 / 不支持格式一律 200 attachment 原字节 (不 500)。假 soffice = fake-soffice.sh。 */
@Tag("data-safety")
@EnabledOnOs(OS.LINUX)
public class FilePreviewTest extends OaIntegrationTest {

    private static final String PASSWORD = "PreviewPwd123";
    private static final byte[] PDF_BYTES = "PDF-NATIVE-BYTES".getBytes(StandardCharsets.UTF_8);
    private static final byte[] DOCX_BYTES = "DOCX-FAKE-BYTES".getBytes(StandardCharsets.UTF_8);
    private static final String CONVERTED = "%PDF-1.4 FAKE-SOFFICE-CONVERTED";
    private static final String PROFILE_ARG = "-env:UserInstallation=file://";
    private static final String CALL = "CALL :: ";
    private static final Path FAKE_DIR = Paths.get("target/preview-fake-soffice").toAbsolutePath();
    private static final Path FAKE_BIN = FAKE_DIR.resolve("soffice");
    private static final Path JOURNAL = FAKE_DIR.resolve("journal.log");
    private static final Path CACHE_DIR = Paths.get("target/test-uploads/preview-cache");
    /** 假 soffice 依赖 POSIX 可执行位与 bash 脚本，Windows 本机不跑 (Linux CI/远端闸覆盖) */
    @BeforeAll
    static void prepareFakeSoffice() throws IOException {
        Files.createDirectories(FAKE_DIR);
        try (InputStream in = FilePreviewTest.class.getResourceAsStream("/fake-soffice.sh")) {
            Files.copy(in, FAKE_BIN, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.setPosixFilePermissions(FAKE_BIN, PosixFilePermissions.fromString("rwxr-xr-x"));
    }

    private String adminCookie;
    private String noPointCookie;

    /** 假 soffice 与 1s 短超时 (B3/B5): 不装 LibreOffice 也能全绿 */
    @DynamicPropertySource
    static void previewProps(DynamicPropertyRegistry registry) {
        registry.add("oa.preview.soffice-bin", FAKE_BIN::toString);
        registry.add("oa.preview.timeout-seconds", () -> "1");
    }

    @BeforeEach
    void setUp() throws IOException {
        adminCookie = asAdmin();
        noPointCookie = asNoPoint();
        setMode("ok");
        Files.deleteIfExists(FAKE_DIR.resolve("finished.marker"));
    }

    // B1/B2: 原生 pdf·图片 inline 原字节, 不调 soffice 不落缓存
    @Test
    void b1NativeFormatsInline() {
        for (String ext : List.of("pdf", "jpg", "jpeg", "png", "gif", "webp", "bmp")) {
            byte[] bytes = ("NATIVE-" + ext).getBytes(StandardCharsets.UTF_8);
            String path = upload("settle", "原件." + ext, bytes);
            ResponseEntity<byte[]> resp = preview(adminCookie, path);
            assertThat(resp.getStatusCode().value()).as(ext).isEqualTo(200);
            assertThat(resp.getBody()).as(ext).isEqualTo(bytes);
            assertThat(resp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).as(ext).contains("inline");
            assertThat(resp.getHeaders().getContentType()).as(ext).isNotNull();
            assertThat(cacheOf(path)).as(ext).doesNotExist();
        }
        assertThat(journalCalls()).isZero();
    }

    // B3: Office 懒转 PDF + 缓存, 二次预览不再拉 soffice
    @Test
    void b3OfficeConvertedAndCached() throws IOException {
        String path = upload("settle", "合同.docx", DOCX_BYTES);
        ResponseEntity<byte[]> first = preview(adminCookie, path);
        assertThat(first.getStatusCode().value()).isEqualTo(200);
        assertThat(first.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(first.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).contains("inline");
        assertThat(new String(first.getBody(), StandardCharsets.UTF_8)).isEqualTo(CONVERTED);
        assertThat(cacheOf(path)).exists();
        assertThat(Files.readString(cacheOf(path))).isEqualTo(CONVERTED);
        assertThat(journalCalls()).isEqualTo(1);
        ResponseEntity<byte[]> second = preview(adminCookie, path);
        assertThat(second.getBody()).isEqualTo(first.getBody());
        assertThat(journalCalls()).isEqualTo(1);
        // 其余五种 Office 扩展名同走转换 (格式判定单源)
        for (String ext : List.of("doc", "xls", "xlsx", "ppt", "pptx")) {
            String other = upload("settle", "件." + ext, DOCX_BYTES);
            ResponseEntity<byte[]> resp = preview(adminCookie, other);
            assertThat(resp.getHeaders().getContentType()).as(ext).isEqualTo(MediaType.APPLICATION_PDF);
            assertThat(resp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).as(ext).contains("inline");
        }
        assertThat(journalCalls()).isEqualTo(6);
    }

    // B4: 缺 soffice → 200 attachment 原字节, 无 500, 无缓存产物
    @Test
    void b4MissingSofficeFallsBack() throws IOException {
        String path = upload("settle", "缺件.docx", DOCX_BYTES);
        Path moved = FAKE_BIN.resolveSibling("soffice.off");
        Files.move(FAKE_BIN, moved, StandardCopyOption.REPLACE_EXISTING);
        try {
            for (int i = 0; i < 2; i++) {
                assertDegraded(path, "缺件" + i);
            }
        } finally {
            Files.move(moved, FAKE_BIN, StandardCopyOption.REPLACE_EXISTING);
        }
        assertThat(journalCalls()).isZero();
    }

    // B5a/b: 假 soffice 非 0 退出 / 无输出 → 清临时 profile, 无缓存, 200 attachment 原字节
    @Test
    void b5ConversionFailureFallsBack() throws IOException {
        for (String mode : List.of("exit1", "nooutput")) {
            setMode(mode);
            String path = upload("settle", "失败件-" + mode + ".docx", DOCX_BYTES);
            assertDegraded(path, mode);
            assertThat(journalCalls()).as(mode).isEqualTo(1);
            assertProfileCleaned(mode);
        }
    }

    // B5c: sleep 超 1s 短超时 → 强杀子进程, 清临时 profile, 无缓存, 及时 200 attachment 原字节
    @Test
    void b5TimeoutKilledAndFallsBack() throws IOException {
        setMode("sleep");
        String path = upload("settle", "超时.docx", DOCX_BYTES);
        int tempDirs = previewTempDirCount();
        long start = System.nanoTime();
        assertDegraded(path, "sleep");
        assertThat((System.nanoTime() - start) / 1_000_000).as("超时强杀, 不等 soffice 睡满 60s").isLessThan(20_000);
        assertThat(FAKE_DIR.resolve("finished.marker")).doesNotExist();
        assertThat(previewTempDirCount()).as("临时 profile + 输出目录已清").isEqualTo(tempDirs);
        assertThat(journalCalls()).as("单次预览不重复拉起 soffice").isLessThanOrEqualTo(1);
        assertProfileCleaned("sleep");
    }

    // B6: 同闸与非法输入 (越界/缺件 FILE-0001, 无点取他域件 AUTH-403, 未登录 401)
    @Test
    void b6GateAndIllegalInput() {
        assertThat(codeOf(preview(adminCookie, "../../application.yml"))).isEqualTo("FILE-0001");
        assertThat(codeOf(preview(adminCookie, "/etc/passwd"))).isEqualTo("FILE-0001");
        assertThat(codeOf(preview(adminCookie, "settle/202609/deadbeefdead_missing.pdf"))).isEqualTo("FILE-0001");
        String settlePath = upload("settle", "他域件.pdf", PDF_BYTES);
        assertThat(bodyOf(preview(noPointCookie, settlePath))).contains("AUTH-403");
        assertThat(preview(null, settlePath).getStatusCode().value()).isEqualTo(401);
    }

    // B7: 不支持格式 (zip/txt) → 200 attachment 原字节, 不 inline 不转换
    @Test
    void b7UnsupportedFormatsFallBack() {
        for (String name : List.of("包.zip", "说明.txt")) {
            byte[] bytes = ("RAW-" + name).getBytes(StandardCharsets.UTF_8);
            String path = upload("settle", name, bytes);
            ResponseEntity<byte[]> resp = preview(adminCookie, path);
            assertThat(resp.getStatusCode().value()).as(name).isEqualTo(200);
            assertThat(resp.getBody()).as(name).isEqualTo(bytes);
            assertThat(resp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).as(name).contains("attachment");
            assertThat(cacheOf(path)).as(name).doesNotExist();
        }
        assertThat(journalCalls()).isZero();
    }

    // ---------- 夹具 ----------

    private void assertDegraded(String path, String label) {
        ResponseEntity<byte[]> resp = preview(adminCookie, path);
        assertThat(resp.getStatusCode().value()).as(label).isEqualTo(200);
        assertThat(resp.getBody()).as(label).isEqualTo(DOCX_BYTES);
        assertThat(resp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).as(label).contains("attachment");
        assertThat(resp.getHeaders().getContentType()).as(label).isNotEqualTo(MediaType.APPLICATION_PDF);
        assertThat(cacheOf(path)).as(label).doesNotExist();
    }
    // 已记下的假 soffice 调用必带独立临时 profile 且用完即清 (超时轮杀得早可能未记上, 由临时目录残留数兜底)
    private void assertProfileCleaned(String label) {
        journalLines().stream().filter(l -> l.startsWith(CALL)).findFirst().ifPresent(call -> {
            int at = call.indexOf(PROFILE_ARG);
            assertThat(at).as(label + " 转换必带独立临时 profile: " + call).isNotNegative();
            assertThat(Paths.get(call.substring(at + PROFILE_ARG.length()).split(" ", 2)[0]))
                    .as(label + " 临时 profile 用完即清").doesNotExist();
        });
    }
    // 转换临时目录 (oa-preview-*, 含 profile 与输出) 残留数: 预览前后须一致
    private static int previewTempDirCount() {
        File[] left = new File(System.getProperty("java.io.tmpdir")).listFiles((d, n) -> n.startsWith("oa-preview-"));
        return left == null ? 0 : left.length;
    }
    private String asAdmin() {
        ensureUser("pv_admin", "PV·管理员", PASSWORD);
        grantAdminRole("pv_admin");
        return loginSession("pv_admin", PASSWORD);
    }

    /** 无点账号: 自建角色 (不踩共享临时库被 auth.sql 灌过点的预置角色, 照 FileKb5ExtensionTest 先例) */
    private String asNoPoint() {
        Long roleId = jdbc.queryForList("select id from sys_role where role_key = ?", Long.class, "pvstaff")
                .stream().findFirst().orElseGet(() -> jdbc.queryForObject("""
                        insert into sys_role (name, role_key, order_num, data_scope, status, is_preset)
                        values ('PV·无点角色', 'pvstaff', 999, 1, 0, false) returning id
                        """, Long.class));
        Long userId = ensureUser("pv_nopoint", "PV·无点账号", PASSWORD);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?) "
                + "on conflict (user_id, role_id) do nothing", userId, roleId);
        return loginSession("pv_nopoint", PASSWORD);
    }

    /** 假 soffice 模式 + 清调用记录 (每轮独立计数) */
    private void setMode(String mode) throws IOException {
        Files.writeString(FAKE_DIR.resolve("mode"), mode);
        Files.writeString(JOURNAL, "");
    }
    private static Path cacheOf(String relPath) {
        return CACHE_DIR.resolve(sha256(relPath) + ".pdf");
    }
    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
    /** 假 soffice 调用记录 (一行 CALL = 一次调用) */
    private static List<String> journalLines() {
        try {
            return Files.readAllLines(JOURNAL);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
    private static long journalCalls() {
        return journalLines().stream().filter(l -> l.startsWith(CALL)).count();
    }
    private String upload(String biz, String fileName, byte[] bytes) {
        HttpHeaders part = new HttpHeaders();
        part.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("biz", biz);
        // MultipartFile 要有文件名才落对磁盘名, ByteArrayResource 默认不给
        form.add("file", new HttpEntity<>(new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return fileName;
            }
        }, part));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.add(HttpHeaders.COOKIE, adminCookie);
        ResponseEntity<String> up = rest.exchange("/api/file/upload", HttpMethod.POST,
                new HttpEntity<>(form, headers), String.class);
        assertThat(up.getBody()).contains("\"code\":\"OK\"");
        return JsonPath.read(up.getBody(), "$.data.path");
    }
    /** 传 URI 而非 String: 免 TestRestTemplate 对已编码 % 二次编码 (FileKb5ExtensionTest 同款) */
    private ResponseEntity<byte[]> preview(String session, String path) {
        HttpHeaders headers = new HttpHeaders();
        if (session != null) {
            headers.add(HttpHeaders.COOKIE, session);
        }
        String uri = "/api/file/preview?path="
                + URLEncoder.encode(path, StandardCharsets.UTF_8).replace("+", "%20");
        return rest.exchange(URI.create(uri), HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
    }
    /** 失败是 envelope、成功是二进制 —— 无 code 键返空串让断言先红在状态码上 */
    private static String codeOf(ResponseEntity<byte[]> resp) {
        String body = bodyOf(resp);
        return body.contains("\"code\"") ? JsonPath.parse(body).read("$.code", String.class) : "";
    }

    private static String bodyOf(ResponseEntity<byte[]> resp) {
        return resp.getBody() == null ? "" : new String(resp.getBody(), StandardCharsets.UTF_8);
    }
}
