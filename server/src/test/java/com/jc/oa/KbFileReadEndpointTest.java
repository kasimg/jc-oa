package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.util.UriComponentsBuilder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * KB3 公司资料域读端点 HTTP 级测试 (任务计划 2026-10-19 刀③): GET /api/kbfiles ——
 * 壳形状 {rows, hiddenColumns} + 关键字 (title/note 大小写不敏感) / 类目精确筛选 +
 * id desc 新在前排序 + supplier 基线整键不发 (readAcl[kbfiles].denyBases 词表钉, V66 授勾
 * 收回同判据); 行裁/fieldAcl 判定本体由 ReadGateParityTest/金片兜, 这里钉 HTTP 层行为。
 */
@Tag("data-safety")
public class KbFileReadEndpointTest extends OaIntegrationTest {

    private static final String PASSWORD = "KbRead123";

    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private String bizCookie;
    private String supCookie;
    private long bizUserId;

    @BeforeEach
    void establishSessions() {
        bizCookie = login(asUserWithRole("kb_read_biz", "公司资料读端点·商务", "business"));
        bizUserId = jdbc.queryForObject(
                "select id from sys_user where username = 'kb_read_biz'", Long.class);
        supCookie = login(asUserWithRole("kb_read_sup", "公司资料读端点·供应商", "supplier"));
    }

    @AfterEach
    void cleanTable() {
        cleanTables("kb_file");
    }

    @Test
    @SuppressWarnings("unchecked")
    void servesShellRowsNewestFirstWithRowShape() {
        insertKb(9101, "制度定稿 A", "制度定稿", "旧资料", null);
        insertKb(9102, "合同模板 B", "合同模板", null,
                "[{\"path\":\"kbfile/202610/aa_contract.pdf\",\"name\":\"合同.pdf\","
                        + "\"size\":1024,\"type\":\"application/pdf\"}]");
        String body = get("/api/kbfiles", bizCookie);
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        assertThat(rows).hasSize(2); // 用例自包含: @BeforeEach 建会话 @AfterEach 清表, 无跨用例残留

        // 新在前: identity 主键单调 = 上传时间倒序
        assertThat(rows.get(0).get("id")).isEqualTo("9102");
        Map<String, Object> row = rows.stream()
                .filter(r -> "9102".equals(r.get("id"))).findFirst().orElseThrow();
        assertThat(row).containsKeys("id", "title", "cat", "note", "files",
                "createdBy", "createdByName", "createdByDeptId", "createdByDeptName",
                "createdAt", "updatedAt");
        assertThat(row.get("title")).isEqualTo("合同模板 B");
        assertThat(row.get("cat")).isEqualTo("合同模板");
        assertThat(row.get("note")).isEqualTo(""); // 可空文本归一 ""
        // files JSONB → 具名数组: path/name/size/type 四键, size 保 number (Long 会转字符串)
        Map<String, Object> file = ((List<Map<String, Object>>) row.get("files")).get(0);
        assertThat(file).containsKeys("path", "name", "size", "type");
        assertThat(file.get("name")).isEqualTo("合同.pdf");
        assertThat(file.get("size")).isEqualTo(1024);
        // 壳另一半: hiddenColumns 与聚合 columnAcl 同语义 (无隐藏列 = 空 Map)
        assertThat(JsonPath.<Map<String, Object>>read(body, "$.data.hiddenColumns")).isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void keywordMatchesTitleAndNoteCaseInsensitive() {
        insertKb(9201, "Q4 Report 部门制度", "制度定稿", null, null);
        insertKb(9202, "报销单模板", "表单模板", "含 Q4 report 填写说明", null);
        insertKb(9203, "VI 源文件", "VI 源文件", "不沾关键字", null);
        // title 命中, 大小写不敏感 (Q4 ↔ q4); 两行命中 = title 轨 + note 轨
        List<Map<String, Object>> hits = JsonPath.parse(
                        getWithParams(bizCookie, "keyword", "q4 report")).read("$.data.rows");
        assertThat(hits).extracting(r -> r.get("id")).containsExactlyInAnyOrder("9201", "9202");
    }

    @Test
    void catFilterIsExactAndComposableWithKeyword() {
        insertKb(9301, "制度 A", "制度定稿", null, null);
        insertKb(9302, "制度 B", "表单模板", null, null);
        insertKb(9303, "扫描件 C", "扫描件", null, null);
        // 类目精确 (不模糊): "制度定稿" 不吃 "制度"
        List<Map<String, Object>> byCat = JsonPath.parse(
                        getWithParams(bizCookie, "cat", "制度定稿")).read("$.data.rows");
        assertThat(byCat).extracting(r -> r.get("id")).containsExactly("9301");
        // 关键字 + 类目叠加
        List<Map<String, Object>> both = JsonPath.parse(
                        getWithParams(bizCookie, "keyword", "制度", "cat", "表单模板")).read("$.data.rows");
        assertThat(both).extracting(r -> r.get("id")).containsExactly("9302");
    }

    @Test
    void supplierBaselineIsDeniedWholeKey() {
        insertKb(9401, "内部资料", "制度定稿", null, null);
        // V66 收回授勾同判据 (denyBases=["supplier"]): 整键不发 = rows null; 门户 sid 会话
        // 走 selfNarrowed 白名单外恒不发 (BootstrapNarrower 既有闸, 另轨不在此测)
        assertThat(JsonPath.<Object>read(get("/api/kbfiles", supCookie), "$.data.rows")).isNull();
        // 内部角色 (business) 同一行可见
        assertThat(JsonPath.<List<Object>>read(get("/api/kbfiles", bizCookie), "$.data.rows"))
                .hasSize(1);
    }

    // ---------- 夹具 ----------

    private void insertKb(long id, String title, String cat, String note, String files) {
        jdbc.update("""
                insert into kb_file (id, title, cat, note, files, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?, ?::jsonb, ?, now(), now())
                """, id, title, cat, note, files == null ? "[]" : files, bizUserId);
    }

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 带查询参的 GET: UriComponentsBuilder 编码后以 URI 对象发出 (TestRestTemplate 对字符串
     * URL 会二次编码 %, 中文/空格参数须走此helper) */
    private String getWithParams(String session, String... kv) {
        UriComponentsBuilder b = UriComponentsBuilder.fromPath("/api/kbfiles");
        for (int i = 0; i < kv.length; i += 2) {
            b.queryParam(kv[i], kv[i + 1]);
        }
        ResponseEntity<String> resp = rest.exchange(b.build().encode().toUri(), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String asUserWithRole(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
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
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, PASSWORD);
    }
}
