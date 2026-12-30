package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.system.mapper.SysUserMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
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

    // ---------- 通道夹具 ----------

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
        // 传 URI 而非 String: TestRestTemplate 的 String 重载会把已编码的 % 再编一次 (路径含中文与空格)
        URI uri = URI.create("/api/file/download?path="
                + URLEncoder.encode(path, StandardCharsets.UTF_8).replace("+", "%20"));
        return rest.exchange(uri, HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
    }

    private static String code(ResponseEntity<String> resp) {
        return code(resp.getBody());
    }

    /** envelope 取值简写 (JsonPath 静态 read 不收 Class 形参, 一律走 parse().read()) */
    private static <T> T at(String body, String path, Class<T> type) {
        return JsonPath.parse(body).read(path, type);
    }

    /** 下载成功是二进制、失败才是 envelope —— 无 code 键即返回空串让断言先红在状态码上 */
    private static String codeOf(ResponseEntity<byte[]> resp) {
        String body = resp.getBody() == null ? "" : new String(resp.getBody(), StandardCharsets.UTF_8);
        return body.contains("\"code\"") ? code(body) : "";
    }

    /** MultipartFile 要有文件名才落对磁盘名, ByteArrayResource 默认不给 */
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
