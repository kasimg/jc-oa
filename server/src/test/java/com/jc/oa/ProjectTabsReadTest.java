package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 数据域页签权限 · 项目页签读口 (GET /api/projectTabs?tab=pm|biz|member|assistant|all) 与
 * PM 基线收窄的 HTTP 级验收 (docs/任务计划-数据域页签权限-2026-12-17.md §3.1 例表):
 * 五签各一个服务端裁行分支 + 一个权限点; 缺/非法 tab PRJ-0066; 无该签权限点 PRJ-0067 不回落;
 * 行形同 /api/projects, hiddenColumns 沿用 projects 口径; /api/projects 侧 PM 只认负责人组、
 * pa(employee) 保持四组。
 */
public class ProjectTabsReadTest extends ProjectTestSupport {

    private static final String PW = "ProjTabs123";
    private static final String PM_NAME = "白慧娟页签测";
    private static final String BIZ_NAME = "林川页签测";
    private static final String PA_NAME = "陈珊页签测";
    private static final String SUN_NAME = "孙晓页签测";
    private static final String ALL_NAME = "管理员页签测";
    private static final String OTHER_NAME = "沈枭雄页签测";

    private String pmCookie;
    private String bizCookie;
    private String paCookie;
    private String sunCookie;
    private String memberCookie;
    private String allCookie;

    @BeforeEach
    void seedTabsFixture() {
        seedProject("PRJ-TAB-BAI-PM", "白慧娟负责项目", "2026-12-04", PM_NAME,
                "[\"" + PM_NAME + "\"]", "[\"" + BIZ_NAME + "\"]", BIZ_NAME,
                "[\"" + OTHER_NAME + "\"]", "[]");
        seedProject("PRJ-TAB-LIN-BIZ", "林川商务项目", "2026-12-03", BIZ_NAME,
                "[\"" + BIZ_NAME + "\"]", "[\"" + BIZ_NAME + "\"]", BIZ_NAME,
                "[\"" + OTHER_NAME + "\"]", "[]");
        seedProject("PRJ-TAB-CHEN-ASSIST", "陈珊助理项目", "2026-12-02", PM_NAME,
                "[\"" + PM_NAME + "\"]", "[\"管理员\"]", "管理员",
                "[\"" + OTHER_NAME + "\"]", "[\"" + PA_NAME + "\"]");
        seedProject("PRJ-TAB-SUN-MEMBER", "孙晓成员项目", "2026-12-01", OTHER_NAME,
                "[\"" + OTHER_NAME + "\"]", "[\"管理员\"]", "管理员",
                "[\"" + SUN_NAME + "\"]", "[]");
        pmCookie = login(bindRole("prj_tab_pm_u", PM_NAME, "prj_tab_pm_r", "pm", 5,
                "[\"act:project.tab.pm\"]"));
        bizCookie = login(bindRole("prj_tab_biz_u", BIZ_NAME, "prj_tab_biz_r", "business", 1,
                "[\"act:project.tab.biz\"]"));
        paCookie = login(bindRole("prj_tab_pa_u", PA_NAME, "prj_tab_pa_r", "employee", 5,
                "[\"act:project.tab.assistant\"]"));
        sunCookie = login(bindRole("prj_tab_sun_u", SUN_NAME, "prj_tab_sun_r", "pm", 5,
                "[\"act:project.tab.pm\"]"));
        memberCookie = login(bindRole("prj_tab_mem_u", SUN_NAME, "prj_tab_mem_r", "employee", 5,
                "[\"act:project.tab.member\"]"));
        allCookie = login(bindRole("prj_tab_all_u", ALL_NAME, "prj_tab_all_r", "business", 1,
                "[\"act:project.tab.all\"]"));
    }

    @Test
    @DisplayName("pm 签: 白慧娟持 act:project.tab.pm 调 tab=pm → rows = pm 或 pms 含白慧娟的行; hiddenColumns 同 projects")
    @SuppressWarnings("unchecked")
    void pmTabRowsMatchLeaderGroup() {
        String body = get("/api/projectTabs?tab=pm", pmCookie);
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        assertThat(rows).extracting(r -> r.get("id"))
                .containsExactly("PRJ-TAB-BAI-PM", "PRJ-TAB-CHEN-ASSIST");
        // 行形同 /api/projects (ProjectRowView): 顶层标量 + 三组多人尾部在
        assertThat(rows.get(0)).containsKeys("id", "name", "pm", "state", "pms", "bizOwners", "members", "assistants");
        // hiddenColumns 沿用 projects 口径 (新键 → fieldAcl 键映射)
        Map<String, Object> tabHidden = JsonPath.parse(body).read("$.data.hiddenColumns");
        Map<String, Object> projHidden = JsonPath.parse(get("/api/projects", pmCookie))
                .read("$.data.hiddenColumns");
        assertThat(tabHidden).isEqualTo(projHidden);
    }

    @Test
    @DisplayName("biz/member/assistant/all 四签各自裁行: 林川 biz / 陈珊 assistant / 管理员 all")
    @SuppressWarnings("unchecked")
    void bizAssistantAndAllTabs() {
        List<Map<String, Object>> biz = JsonPath.parse(get("/api/projectTabs?tab=biz", bizCookie))
                .read("$.data.rows");
        assertThat(biz).extracting(r -> r.get("id"))
                .containsExactly("PRJ-TAB-BAI-PM", "PRJ-TAB-LIN-BIZ");
        List<Map<String, Object>> assistant = JsonPath.parse(get("/api/projectTabs?tab=assistant", paCookie))
                .read("$.data.rows");
        assertThat(assistant).extracting(r -> r.get("id")).containsExactly("PRJ-TAB-CHEN-ASSIST");
        List<Map<String, Object>> member = JsonPath.parse(get("/api/projectTabs?tab=member", memberCookie))
                .read("$.data.rows");
        assertThat(member).extracting(r -> r.get("id")).containsExactly("PRJ-TAB-SUN-MEMBER");
        List<Map<String, Object>> all = JsonPath.parse(get("/api/projectTabs?tab=all", allCookie))
                .read("$.data.rows");
        assertThat(all).extracting(r -> r.get("id")).contains(
                "PRJ-TAB-BAI-PM", "PRJ-TAB-LIN-BIZ", "PRJ-TAB-CHEN-ASSIST", "PRJ-TAB-SUN-MEMBER");
        // tab=all = 全公司项目行 (与 /api/projects 同源同序)
        List<Map<String, Object>> projectsAll = JsonPath.parse(get("/api/projects", allCookie))
                .read("$.data.rows");
        assertThat(all).extracting(r -> r.get("id")).containsExactlyElementsOf(
                projectsAll.stream().map(r -> r.get("id")).toList());
    }

    @Test
    @DisplayName("拒例: 无该签权限点报 PRJ-0067 不回落; 未知 tab/缺 tab 报 PRJ-0066")
    void tabGatesReject() {
        assertThat(code(get("/api/projectTabs?tab=all", pmCookie))).isEqualTo("PRJ-0067");
        assertThat(code(get("/api/projectTabs?tab=biz", pmCookie))).isEqualTo("PRJ-0067");
        assertThat(code(get("/api/projectTabs?tab=pm", paCookie))).isEqualTo("PRJ-0067");
        assertThat(code(get("/api/projectTabs?tab=foo", pmCookie))).isEqualTo("PRJ-0066");
        assertThat(code(get("/api/projectTabs", pmCookie))).isEqualTo("PRJ-0066");
        assertThat(code(get("/api/projectTabs?tab=", pmCookie))).isEqualTo("PRJ-0066");
    }

    @Test
    @DisplayName("PM 基线收窄 (规则本身): 孙晓(pm) 只认负责人组不见成员项目; 陈珊(pa/employee) 四组见助理项目")
    @SuppressWarnings("unchecked")
    void projectBaselineNarrowingExamples() {
        List<Map<String, Object>> sun = JsonPath.parse(get("/api/projects", sunCookie)).read("$.data.rows");
        assertThat(sun).extracting(r -> r.get("id")).doesNotContain("PRJ-TAB-SUN-MEMBER");
        List<Map<String, Object>> chen = JsonPath.parse(get("/api/projects", paCookie)).read("$.data.rows");
        assertThat(chen).extracting(r -> r.get("id")).containsExactly("PRJ-TAB-CHEN-ASSIST");
        List<Map<String, Object>> bai = JsonPath.parse(get("/api/projects", pmCookie)).read("$.data.rows");
        assertThat(bai).extracting(r -> r.get("id"))
                .containsExactly("PRJ-TAB-BAI-PM", "PRJ-TAB-CHEN-ASSIST");
    }

    // ---------- 夹具 ----------

    private void seedProject(String code, String name, String createdAt, String pm, String pms,
            String bizOwners, String bizOwner, String members, String assistants) {
        jdbc.update("delete from prj_pricing where project_id in "
                + "(select id from prj_project where code = ?)", code);
        jdbc.update("delete from prj_project where code = ?", code);
        jdbc.update("""
                insert into prj_project (code, name, status, customer_id, pm, pms, biz_owners, biz_owner,
                    members, assistants, start_on, created_at, updated_at)
                values (?, ?, 1, 999999999, ?, ?::jsonb, ?::jsonb, ?, ?::jsonb, ?::jsonb, current_date,
                    ?::timestamptz, ?::timestamptz)
                """, code, name, pm, pms, bizOwners, bizOwner, members, assistants,
                createdAt + " 10:00:00+08", createdAt + " 10:00:00+08");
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
                + "values (?, ?, 996, ?, 0, false)", roleKey, roleKey, dataScope);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "?::jsonb from sys_role r where r.role_key = ?",
                "{\"base\":\"" + base + "\",\"points\":" + pointsJson + "}", roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
        return username;
    }

    private String login(String username) {
        return loginSession(username, PW);
    }

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}
