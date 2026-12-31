package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * FA2 六面 (contracts/suppliers、receivables/invoices、bankAccounts/bankFlows、
 * projects/costs、settleApplies/settleBills/reimbursements、customers) 五档角色 golden
 * 存真合并类: 共享身份/端点/切片夹具与金样比对循环, 六份 golden 目录与全部逐字节断言原样保留;
 * 各面数据段显式 id 独占, 仍按哨兵行过滤, 套件内执行序无关。重新生成:
 * {@code mvn test -Dtest=BootstrapGoldenFaceTest -Dgolden.update=true} (server/ 下)。
 */
@Tag("release-boundary")
class BootstrapGoldenFaceTest extends OaIntegrationTest {

    static final ObjectMapper M = new ObjectMapper();

    @Autowired
    TestRestTemplate rest;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PasswordEncoder passwordEncoder;

    long adminId;
    long supUserId;

    private final BootstrapGoldenFaceFixture face1 = new BootstrapGoldenFace1Fixture();
    private final BootstrapGoldenFaceFixture face2 = new BootstrapGoldenFace2Fixture();
    private final BootstrapGoldenFaceFixture face3 = new BootstrapGoldenFace3Fixture();
    private final BootstrapGoldenFaceFixture face4 = new BootstrapGoldenFace4Fixture();
    private final BootstrapGoldenFaceFixture face5 = new BootstrapGoldenFace5Fixture();
    private final BootstrapGoldenFaceFixture face6 = new BootstrapGoldenFace6Fixture();

    void alignRoles() {
        jdbc.execute("update sys_role set role_key = 'pdirector' where role_key = 'project-director'");
        jdbc.execute("update sys_role set role_key = 'bdirector' where role_key = 'business-director'");
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        // V4 的 pm data_scope=1 是迁移期快照; 补齐 employee 改名后的 V483 菜单点确保跨类执行序幂等
        jdbc.execute("update sys_role set data_scope = 5 where role_key = 'pm'");
        jdbc.execute("""
                insert into sys_role_menu (role_id, menu_id)
                select r.id, m.id from sys_role r, sys_menu m
                where r.role_key = 'employee' and r.deleted = false
                  and m.perms in ('act:contract.tab.owner', 'act:reim.tab.mine')
                on conflict (role_id, menu_id) do nothing
                """);
    }

    long ensureFaceUser(String password, String username, String nickname) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (!ids.isEmpty()) {
            return ids.get(0);
        }
        jdbc.update("""
                insert into sys_user (username, nickname, user_type, status, password,
                    must_change_password, created_at, updated_at, deleted)
                values (?, ?, 0, 0, ?, false, now(), now(), false)
                """, username, nickname, passwordEncoder.encode(password));
        return jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
    }

    void bind(String username, String roleKey) {
        long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?) "
                + "on conflict (user_id, role_id) do nothing", userId, roleId);
    }

    String login(String username, String password) {
        return loginSession(username, password);
    }

    String endpoint(String cookie, String key) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, cookie);
        ResponseEntity<String> resp = rest.exchange("/api/" + key, HttpMethod.GET,
                new HttpEntity<>(headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    JsonNode dataOf(String body) throws Exception {
        return M.readTree(body).path("data");
    }

    ObjectNode keySlice(JsonNode rows, Set<String> ids) {
        return keySlice(rows, "id", ids);
    }

    ObjectNode keySlice(JsonNode rows, String field, Set<String> ids) {
        ObjectNode out = M.createObjectNode();
        out.put("present", rows.isArray());
        ArrayNode kept = out.putArray("rows");
        if (rows.isArray()) {
            for (JsonNode row : rows) {
                if (ids.contains(row.path(field).asText())) {
                    kept.add(row);
                }
            }
        }
        return out;
    }

    private void verifyGolden(BootstrapGoldenFaceFixture fixture) throws Exception {
        fixture.seed(this);
        for (Map.Entry<String, String> role : fixture.accounts().entrySet()) {
            String actual = M.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(fixture.slice(this, login(role.getValue(), fixture.password())))
                    .replace("\r\n", "\n"); // Jackson 缩进在 Windows 用 CRLF, golden 统一 LF
            Path file = fixture.goldenDir().resolve(role.getKey() + ".json");
            if (Boolean.getBoolean("golden.update")) {
                Files.createDirectories(fixture.goldenDir());
                Files.writeString(file, actual);
                continue;
            }
            assertThat(Files.exists(file)).as("golden 缺文件 %s (先 -Dgolden.update=true 生成)", file).isTrue();
            assertThat(actual).as("%s golden 逐字节 diff (%s 档) — 响应形状变了, 不许提交",
                    fixture.label(), role.getKey())
                    .isEqualTo(Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n"));
        }
    }

    @Test
    @DisplayName("五档角色 × contracts/suppliers 切片: golden 逐字节零 diff (更新档: -Dgolden.update=true)")
    void face1GoldenSliceMatches() throws Exception {
        verifyGolden(face1);
    }

    @Test
    @DisplayName("五档角色 × receivables/invoices 切片: golden 逐字节零 diff (更新档: -Dgolden.update=true)")
    void face2GoldenSliceMatches() throws Exception {
        verifyGolden(face2);
    }

    @Test
    @DisplayName("五档角色 × bankAccounts/bankFlows 切片: golden 逐字节零 diff (更新档: -Dgolden.update=true)")
    void face3GoldenSliceMatches() throws Exception {
        verifyGolden(face3);
    }

    @Test
    @DisplayName("五档角色 × projects/costs 切片: golden 逐字节零 diff (更新档: -Dgolden.update=true)")
    void face4GoldenSliceMatches() throws Exception {
        verifyGolden(face4);
    }

    @Test
    @DisplayName("五档角色 × settleApplies/settleBills/reimbursements 切片: golden 逐字节零 diff (更新档: -Dgolden.update=true)")
    void face5GoldenSliceMatches() throws Exception {
        verifyGolden(face5);
    }

    @Test
    @DisplayName("五档角色 × customers 切片: golden 逐字节零 diff (更新档: -Dgolden.update=true)")
    void face6GoldenSliceMatches() throws Exception {
        verifyGolden(face6);
    }
}
