package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 工单 05 专项测试: /api/projects、/api/project/{id} 与项目系写闸全面改由 ProjectTabScopeRules 同源驱动。
 */
@Tag("data-safety")
public class ProjectScopeParityTest extends ProjectTestSupport {

    private static final String PW = "ProjParity123";
    private static final String USER_NAME = "同源测试人";
    private static final String OTHER_NAME = "旁人乙";

    private static final String P_PM = "PSP-PM";
    private static final String P_BIZ = "PSP-BIZ";
    private static final String P_MEM = "PSP-MEM";
    private static final String P_AST = "PSP-AST";
    private static final String P_OTHER = "PSP-OTHER";

    @BeforeEach
    void seedFixture() {
        seedProject(P_PM, "PM项目", USER_NAME, "[\"" + USER_NAME + "\"]", "[\"" + OTHER_NAME + "\"]", OTHER_NAME,
                "[\"" + OTHER_NAME + "\"]", "[]", 1);
        seedProject(P_BIZ, "商务项目", OTHER_NAME, "[\"" + OTHER_NAME + "\"]", "[\"" + USER_NAME + "\"]", USER_NAME,
                "[\"" + OTHER_NAME + "\"]", "[]", 1);
        seedProject(P_MEM, "成员项目", OTHER_NAME, "[\"" + OTHER_NAME + "\"]", "[\"" + OTHER_NAME + "\"]", OTHER_NAME,
                "[\"" + USER_NAME + "\"]", "[]", 1);
        seedProject(P_AST, "助理项目", OTHER_NAME, "[\"" + OTHER_NAME + "\"]", "[\"" + OTHER_NAME + "\"]", OTHER_NAME,
                "[\"" + OTHER_NAME + "\"]", "[\"" + USER_NAME + "\"]", 1);
        seedProject(P_OTHER, "他人项目", OTHER_NAME, "[\"" + OTHER_NAME + "\"]", "[\"" + OTHER_NAME + "\"]", OTHER_NAME,
                "[\"" + OTHER_NAME + "\"]", "[]", 5);
    }

    @Test
    @DisplayName("撤掉 act:project.tab.all 后 /api/projects 与 /api/project/{id} 自动收窄为已持个人签并集")
    void revokeTabAllNarrowsProjectsAndSingleRead() {
        String roleKey = "psp_revoke_r";
        String user = bindRole("psp_revoke_u", USER_NAME, roleKey, "business", 1,
                "[\"act:project.tab.all\",\"act:project.tab.pm\",\"act:project.tab.biz\"]");
        String cookie = loginSession(user, PW);

        // 持 all 时可见全部夹具项目
        assertThat(rowIds(get("/api/projects", cookie), "PSP-"))
                .containsExactlyInAnyOrder(P_PM, P_BIZ, P_MEM, P_AST, P_OTHER);
        assertThat(code(get("/api/project/" + P_OTHER, cookie))).isEqualTo("OK");

        // 撤掉 all，仅留 pm + biz → 仅见 PM 与商务项目并集，他人项目单读 PRJ-0001
        updateRolePoints(roleKey, "[\"act:project.tab.pm\",\"act:project.tab.biz\"]");
        assertThat(rowIds(get("/api/projects", cookie), "PSP-"))
                .containsExactlyInAnyOrder(P_PM, P_BIZ);
        assertThat(code(get("/api/project/" + P_OTHER, cookie))).isEqualTo("PRJ-0001");
        assertThat(code(get("/api/project/" + P_MEM, cookie))).isEqualTo("PRJ-0001");
        assertThat(code(get("/api/project/" + P_BIZ, cookie))).isEqualTo("OK");
    }

    @Test
    @DisplayName("无任何项目页签权限点时 (即使 base=business 且 data_scope=1) /api/projects 返回空集且单读 PRJ-0001")
    void noTabPointsReturnsEmptyRegardlessOfRoleScope() {
        String user = bindRole("psp_empty_u", USER_NAME, "psp_empty_r", "business", 1, "[]");
        String cookie = loginSession(user, PW);

        assertThat(rowIds(get("/api/projects", cookie), "PSP-")).isEmpty();
        assertThat(code(get("/api/project/" + P_PM, cookie))).isEqualTo("PRJ-0001");
        assertThat(code(get("/api/project/" + P_BIZ, cookie))).isEqualTo("PRJ-0001");
    }

    @Test
    @DisplayName("项目系写闸 (update/daily-add/daily-del/recycle/forecast) 严格按 ProjectTabScopeRules 判定")
    void writeGatesFollowProjectTabScope() {
        String roleKey = "psp_write_r";
        String user = bindRole("psp_write_u", USER_NAME, roleKey, "business", 1,
                "[\"act:project.tab.pm\",\"act:project.tab.biz\","
                        + "\"act:project.stages\",\"act:project.daily\","
                        + "\"act:status.recycle\",\"act:projectForecast.edit\"]");
        String cookie = loginSession(user, PW);

        // 无 tab.all 且与 P_OTHER 无业务关系 → 全部写闸拒绝
        assertThat(code(post("/api/project/update", cookie,
                Map.of("id", P_OTHER, "name", "越权改", "started", "2026-10-01")))).isEqualTo("PRJ-0001");
        assertThat(code(post("/api/project/daily-add", cookie,
                Map.of("id", P_OTHER, "date", "2026-10-01", "items", List.of())))).isEqualTo("PRJ-0001");
        assertThat(code(post("/api/project/daily-del", cookie,
                Map.of("id", P_OTHER, "dates", List.of("2026-10-01"))))).isEqualTo("PRJ-0001");
        assertThat(code(post("/api/project/recycle", cookie,
                Map.of("id", P_OTHER, "reason", "越权回收")))).isEqualTo("PRJ-0001");
        assertThat(code(post("/api/projectForecast/original", cookie,
                Map.of("project", P_OTHER, "kind", "revenue", "amount", "100", "basis", "越权预估"))))
                .isEqualTo("ACC-0003");

        // 持 tab.biz 命中 P_BIZ 业务关系 → 写闸放行 (不被 PRJ-0001 / ACC-0003 拦截)
        assertThat(code(post("/api/project/update", cookie,
                Map.of("id", P_BIZ, "name", "商务项目已改", "started", "2026-10-01")))).isNotEqualTo("PRJ-0001");
        assertThat(code(post("/api/projectForecast/original", cookie,
                Map.of("project", P_BIZ, "kind", "revenue", "amount", "100", "basis", "商务预估"))))
                .isNotEqualTo("ACC-0003");

        // 授予 tab.all 后 → 可回收他人已收款项目 P_OTHER
        updateRolePoints(roleKey, "[\"act:project.tab.all\",\"act:status.recycle\"]");
        assertThat(code(post("/api/project/recycle", cookie,
                Map.of("id", P_OTHER, "reason", "有全量权限回收")))).isEqualTo("OK");
    }

    // ---------- 夹具 ----------

    private void seedProject(String code, String name, String pm, String pms,
            String bizOwners, String bizOwner, String members, String assistants, int status) {
        jdbc.update("delete from prj_forecast_original where project_id in "
                + "(select id from prj_project where code = ?)", code);
        jdbc.update("delete from prj_pricing where project_id in "
                + "(select id from prj_project where code = ?)", code);
        jdbc.update("delete from prj_project where code = ?", code);
        jdbc.update("""
                insert into prj_project (code, name, status, customer_id, pm, pms, biz_owners, biz_owner,
                    members, assistants, start_on, created_at, updated_at)
                values (?, ?, ?, 999999999, ?, ?::jsonb, ?::jsonb, ?, ?::jsonb, ?::jsonb, current_date,
                    now(), now())
                """, code, name, status, pm, pms, bizOwners, bizOwner, members, assistants);
    }

    private String bindRole(String username, String nickname, String roleKey, String base,
            int dataScope, String pointsJson) {
        Long uid = ensureUser(username, nickname, PW);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)",
                roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 995, ?, 0, false)", roleKey, roleKey, dataScope);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "?::jsonb from sys_role r where r.role_key = ?",
                "{\"base\":\"" + base + "\",\"points\":" + pointsJson + "}", roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
        return username;
    }

    private void updateRolePoints(String roleKey, String pointsJson) {
        jdbc.update("update sys_field_data set data = jsonb_set(data, '{points}', ?::jsonb, true) "
                + "where biz_object = 'sysadmin.role' and biz_id = (select id from sys_role where role_key = ?)",
                pointsJson, roleKey);
    }

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String post(String path, String session, Map<String, Object> body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    @SuppressWarnings("unchecked")
    private static List<String> rowIds(String body, String prefix) {
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        return rows.stream()
                .map(r -> String.valueOf(r.get("id")))
                .filter(id -> id.startsWith(prefix))
                .toList();
    }
}
