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
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 规章制度分配测试夹具 (2026-12-22 权限改造): 组织树走 V163 演示树只读
 * (SEED-BASEOPS ⊃ SEED-CZ; SEED-TECH 总部不在其下), 员工档走 91xx 段自建自清,
 * 角色 kbaout/kbarole 自建自清。
 */
public abstract class KbFileAssignTestSupport extends KbFileTestSupport {

    protected String adminCookie;
    protected String upCookie;
    protected String outCookie;
    protected String czCookie;
    protected String techCookie;
    protected String noEmpCookie;
    protected String roleOnlyCookie;
    protected String bothCookie;
    protected long outUserId;
    protected long roleId;
    protected long baseopsDept;

    @BeforeEach
    void establishSessions() {
        seedRoleCarrier("business", "act:kbfile.upload");
        adminCookie = asUserWithRole("kb_assign_admin", "资料分配·管理员", "admin");
        upCookie = asUserWithRole("kb_assign_up", "资料分配·上传人", "business");
        outCookie = asUserWithRole("kb_assign_out", "资料分配·名单外", "kbaout");
        outUserId = userIdOf("kb_assign_out");
        baseopsDept = deptId("SEED-BASEOPS");
        czCookie = userInDept("kb_assign_cz", "资料分配·常州", deptId("SEED-CZ"), "kbaout");
        techCookie = userInDept("kb_assign_tech", "资料分配·技术", deptId("SEED-TECH"), "kbaout");
        noEmpCookie = asUserWithRole("kb_assign_noemp", "资料分配·无员工档", "kbaout");
        roleId = roleIdOf("kbarole", "分配测试角色");
        roleOnlyCookie = asUserWithRole("kb_assign_roleonly", "资料分配·仅角色", "kbarole");
        bothCookie = userInDept("kb_assign_both", "资料分配·部门兼角色", deptId("SEED-CZ"), "kbarole");
    }

    @AfterEach
    void cleanFixtures() {
        cleanTables("kb_file");
        jdbc.update("delete from hros_employee where emp_no like '91kb_assign%'");
        unseedRoleCarrier("business", "act:kbfile.upload");
        for (String key : List.of("kbaout", "kbarole")) {
            jdbc.update("delete from sys_field_data where biz_id = "
                    + "(select id from sys_role where role_key = ?)", key);
            jdbc.update("delete from sys_user_role where role_id = "
                    + "(select id from sys_role where role_key = ?)", key);
            jdbc.update("delete from sys_role where role_key = ?", key);
        }
    }

    protected String createBy(String cookie, String rel) {
        return createWithFiles(cookie, rel == null ? null : filesJsonWith(rel));
    }

    protected String filesJsonWith(String rel) {
        return "[{\"path\":\"" + rel + "\",\"name\":\"件.pdf\",\"size\":1,\"type\":\"application/pdf\"}]";
    }

    protected String postAssign(String cookie, Map<String, Object> body) {
        var resp = exchange(cookie, HttpMethod.POST, "/api/kbfile/assign", body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected List<String> visibleIds(String cookie) {
        String body = exchange(cookie, HttpMethod.GET, "/api/kbfiles").getBody();
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.read(body, "$.data.rows");
        return rows.stream().map(r -> String.valueOf(r.get("id"))).toList();
    }

    protected String assignJson(String id) {
        return jdbc.queryForObject("select assign::text from kb_file where id = ?",
                String.class, Long.parseLong(id));
    }

    protected ResponseEntity<String> download(String cookie, String rel) {
        return fileGet("/api/file/download?path=", cookie, rel);
    }

    protected ResponseEntity<String> preview(String cookie, String rel) {
        return fileGet("/api/file/preview?path=", cookie, rel);
    }

    private ResponseEntity<String> fileGet(String prefix, String cookie, String rel) {
        String uri = prefix + URLEncoder.encode(rel, StandardCharsets.UTF_8).replace("+", "%20");
        return rest.exchange(URI.create(uri), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), String.class);
    }

    protected long userIdOf(String username) {
        return jdbc.queryForObject("select id from sys_user where username = ?",
                Long.class, username);
    }

    protected long deptId(String serialNo) {
        return jdbc.queryForObject(
                "select id from hros_department where serial_no = ? and deleted = false",
                Long.class, serialNo);
    }

    protected long roleIdOf(String roleKey, String roleName) {
        List<Long> ids = jdbc.queryForList(
                "select id from sys_role where role_key = ?", Long.class, roleKey);
        if (!ids.isEmpty()) {
            return ids.get(0);
        }
        jdbc.update("""
                insert into sys_role (name, role_key, order_num, data_scope, status, is_preset)
                values (?, ?, 999, 1, 0, false)
                """, roleName, roleKey);
        return jdbc.queryForObject(
                "select id from sys_role where role_key = ?", Long.class, roleKey);
    }

    /** 账号 + 员工档 (挂部门), 回 cookie; emp_no 走 91xx 段自建自清 */
    protected String userInDept(String username, String nickname, long deptId, String roleKey) {
        String cookie = asUserWithRole(username, nickname, roleKey);
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id,
                    work_status, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE values (?, ?, 1, ?, ?, 1, now(), now(), false)
                """, "91" + username, nickname, deptId, userIdOf(username));
        return cookie;
    }
}