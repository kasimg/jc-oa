package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 公司资料 zip 打包下载 HTTP 级测试 (任务计划 2026-12-15, 2026-12-16 测后改单二/三改):
 * GET /api/file/zip?biz=kbfile&id= —— FileController SPI 委托 KbFileZipSource,
 * 闸与单件下载同源 (KbFileAssignGate.canRead); 流式体 TestRestTemplate 全量缓冲后断言。
 * 账号走 kb_zip_* 段自建自清 (与 KbFileAssignEndpointTest 同 JVM 共库不串)。
 */
@Tag("data-safety")
public class KbFileZipEndpointTest extends KbFileTestSupport {

    private String adminCookie;
    private String upCookie;
    private String outCookie;
    private String czCookie;
    private long czUserId;

    @BeforeEach
    void establishSessions() {
        seedRoleCarrier("business", "act:kbfile.upload");
        adminCookie = asUserWithRole("kb_zip_admin", "资料打包·管理员", "admin");
        upCookie = asUserWithRole("kb_zip_up", "资料打包·上传人", "business");
        outCookie = asUserWithRole("kb_zip_out", "资料打包·名单外", "kbzout");
        czCookie = asUserWithRole("kb_zip_cz", "资料打包·被分配人", "kbzout");
        czUserId = userIdOf("kb_zip_cz");
    }

    @AfterEach
    void cleanFixtures() {
        cleanTables("kb_file");
        unseedRoleCarrier("business", "act:kbfile.upload");
        jdbc.update("delete from sys_field_data where biz_id = "
                + "(select id from sys_role where role_key = 'kbzout')");
        jdbc.update("delete from sys_user_role where role_id = "
                + "(select id from sys_role where role_key = 'kbzout')");
        jdbc.update("delete from sys_role where role_key = 'kbzout'");
    }

    @Test
    void zipBundlesAllAttachmentsWithSameGate() throws Exception {
        String rel1 = plantDiskFile("444444444444_z1.pdf");
        String rel2 = plantDiskFile("555555555555_z2.pdf");
        String id = createWithFiles(upCookie, "[{\"path\":\"" + rel1 + "\",\"name\":\"件.pdf\",\"size\":1,\"type\":\"application/pdf\"},"
                + "{\"path\":\"" + rel2 + "\",\"name\":\"件.pdf\",\"size\":1,\"type\":\"application/pdf\"}]");
        // 未分配 = 仅上传人/admin 可下载: 名单外 zip 同闸 AUTH-403
        assertThat(code(new String(zipBytes(outCookie, id).getBody(), StandardCharsets.UTF_8)))
                .isEqualTo("AUTH-403");
        assertThat(zipBytes(upCookie, id).getStatusCode().value()).isEqualTo(200);
        assertThat(zipBytes(adminCookie, id).getStatusCode().value()).isEqualTo(200);
        // 显式分配给 cz: cz 拿到 zip 一包两件 (重名条目去重不覆盖); 名单外仍拒
        postAssign(upCookie, Map.of("id", id, "userIds", List.of(czUserId)));
        ResponseEntity<byte[]> resp = zipBytes(czCookie, id);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getHeaders().getFirst(HttpHeaders.CONTENT_TYPE)).contains("application/zip");
        assertThat(resp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains("attachment").contains(".zip");
        assertThat(entryNames(resp.getBody())).containsExactly("件.pdf", "件 (1).pdf");
        assertThat(code(new String(zipBytes(outCookie, id).getBody(), StandardCharsets.UTF_8)))
                .isEqualTo("AUTH-403");
        assertThat(zipBytes(upCookie, id).getStatusCode().value()).isEqualTo(200);
        assertThat(zipBytes(adminCookie, id).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void zipErrorPathsFoldBusinessCodes() {
        // 行不存在/空 id → KBF-0003; 无实体附件 → KBF-0005; biz 无登记实现 → AUTH-403
        assertThat(code(zipText(upCookie, "999999"))).isEqualTo("KBF-0003");
        assertThat(code(zipText(upCookie, " "))).isEqualTo("KBF-0003");
        String emptyId = createWithFiles(upCookie, null);
        assertThat(code(zipText(upCookie, emptyId))).isEqualTo("KBF-0005");
        var unknown = rest.exchange(URI.create("/api/file/zip?biz=ghost&id=1"), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(upCookie)), String.class);
        assertThat(code(unknown.getBody())).isEqualTo("AUTH-403");
    }

    // ---------- 夹具 ----------

    /** zip 打包下载 (byte[] 体; 失败信封也是 200, 由调用方判) */
    private ResponseEntity<byte[]> zipBytes(String cookie, String id) {
        return rest.exchange(URI.create("/api/file/zip?biz=kbfile&id=" + enc(id)), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), byte[].class);
    }

    private String zipText(String cookie, String id) {
        return new String(zipBytes(cookie, id).getBody(), StandardCharsets.UTF_8);
    }

    private static String enc(String v) {
        return URLEncoder.encode(v, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** zip 条目名清单 (顺序 = 写入序) */
    private static List<String> entryNames(byte[] bytes) throws Exception {
        List<String> names = new ArrayList<>();
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (ZipEntry e = zin.getNextEntry(); e != null; e = zin.getNextEntry()) {
                names.add(e.getName());
            }
        }
        return names;
    }

    private String postAssign(String cookie, Map<String, Object> body) {
        var resp = exchange(cookie, HttpMethod.POST, "/api/kbfile/assign", body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private long userIdOf(String username) {
        return jdbc.queryForObject("select id from sys_user where username = ?",
                Long.class, username);
    }
}