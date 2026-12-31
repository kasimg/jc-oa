package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目域读端点 HTTP 级测试 (B3, 照 B2 样板三件套 + pm 基线生效钉): GET /api/projects ——
 * 壳形状 {rows, hiddenColumns} + 行内 customerName/customerShort 两格 (Q-C 跨域显示铁律首刀) +
 * 端点 ≡ 聚合 tables.projects 对拍 (同 View 两口一源) + pm 基线「只能看简称」(V59:
 * customerShort 在 / customerName 被 HIDE 整键不发) + employee mine 行裁空行集。
 */
public class ProjectDomainReadEndpointTest extends ProjectTestSupport {

    /** 客户显示桩: code 唯一自由文本, short_name 非必填但显示桩显式给值 */
    private long insertCustomerRef(String code, String name, String shortName) {
        jdbc.queryForObject(
                "insert into cus_customer (code, name, short_name, status, biz_owners, biz_owner) values (?, ?, ?, 0, '管理员', '管理员') returning id",
                Long.class, code, name, shortName);
        return jdbc.queryForObject("select id from cus_customer where code = ?", Long.class, code);
    }

    @Test
    @SuppressWarnings("unchecked")
    void projectsEndpointServesRowsWithCustomerFields() {
        long custId = insertCustomerRef("EP-PRJ-C1", "端点冒烟客户全称", "端点简称");
        insertProject("EP-PRJ-1", "端点冒烟项目", 1, custId);
        insertProject("EP-PRJ-0", "悬空客户项目", 1, null);
        String body = get("/api/projects", cookie);
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        Map<String, Object> row = rows.stream()
                .filter(r -> "EP-PRJ-1".equals(r.get("id"))).findFirst().orElseThrow();
        // Q-C 两格随行 (admin 全称档 V59): wire 键独立命名 = 独立开关
        assertThat(row.get("customerName")).isEqualTo("端点冒烟客户全称");
        assertThat(row.get("customerShort")).isEqualTo("端点简称");
        // 悬空 customerId: customer "" 同律, 两格空串不出 null
        Map<String, Object> dangling = rows.stream()
                .filter(r -> "EP-PRJ-0".equals(r.get("id"))).findFirst().orElseThrow();
        assertThat(dangling.get("customerName")).isEqualTo("");
        assertThat(dangling.get("customerShort")).isEqualTo("");
        // 壳另一半: hiddenColumns 与聚合 columnAcl 同语义 (形状钉)
        assertThat(JsonPath.<Map<String, Object>>read(body, "$.data.hiddenColumns")).isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void pmSeesShortOnlyBaselinePinned() {
        // 测试库只跑 Flyway: 角色行是 V4 旧键 (staff), seed 改名链这里手工补 (B2 同款)
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        long custId = insertCustomerRef("EP-PRJ-C2", "pm 档客户全称", "pm 档简称");
        String pmName = "项目域端点pm";
        String pmUser = asUserWithRole("prj_read_pm", pmName, "pm");
        jdbc.update("""
                insert into prj_project (code, name, status, customer_id, pm, pms, biz_owners, biz_owner, start_on)
                values (?, ?, 1, ?, ?, '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员', current_date)
                """, "EP-PRJ-PM", "pm 档项目", custId, pmName);
        String body = get("/api/projects", login(pmUser));
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        Map<String, Object> row = rows.stream()
                .filter(r -> "EP-PRJ-PM".equals(r.get("id"))).findFirst().orElseThrow();
        // V59 pm 基线: 简称可读 (用户裁决「PM 只能看简称」闭环), 全称 HIDE = 整键消失
        assertThat(row.get("customerShort")).isEqualTo("pm 档简称");
        assertThat(row).doesNotContainKey("customerName");
    }

    @Test
    @SuppressWarnings("unchecked")
    void pmRoleRowsTrimmedToOwnProjects() {
        // V308 前症状钉: 生产 Flyway-only 库 pm 角色 data_scope=1 (全公司) → scope=all
        // 短路 mine 行裁, PM 账号看见全公司项目。V308 改 5 后只回自己负责/参与的项目。
        long custId = insertCustomerRef("EP-PRJ-C5", "PM 收窄客户", "PM 收窄简称");
        String pmName = "项目域端点PM角色";
        String otherName = "项目域端点他人";
        String pmUser = asUserWithRole("prj_read_pm_scope", pmName, "pm");
        jdbc.update("""
                insert into prj_project (code, name, status, customer_id, pm, pms, biz_owners, biz_owner, start_on)
                values (?, ?, 1, ?, ?, ?::jsonb, '["管理员"]'::jsonb, '管理员', current_date)
                """, "EP-PRJ-PM-OWN", "PM 自己项目", custId, pmName, "[\"" + pmName + "\"]");
        jdbc.update("""
                insert into prj_project (code, name, status, customer_id, pm, pms, biz_owners, biz_owner, start_on)
                values (?, ?, 1, ?, ?, ?::jsonb, '["管理员"]'::jsonb, '管理员', current_date)
                """, "EP-PRJ-PM-OTHER", "他人项目", custId, otherName, "[\"" + otherName + "\"]");
        List<Map<String, Object>> rows = JsonPath.parse(get("/api/projects", login(pmUser))).read("$.data.rows");
        assertThat(rows).extracting(r -> r.get("id")).containsExactly("EP-PRJ-PM-OWN");
    }

    @Test
    @SuppressWarnings("unchecked")
    void endpointRowsMatchAggregateByteForByte() {
        // 同一身份同一键: 端点 rows ≡ bootstrap tables.projects (行 View 同形, 两口一源 HTTP 级对拍)
        List<Map<String, Object>> endpointRows = JsonPath.parse(get("/api/projects", cookie)).read("$.data.rows");
        Object aggregateRows = rows("projects");
        assertThat(aggregateRows).isNotNull();
        assertThat(JsonPath.parse(endpointRows).jsonString())
                .isEqualTo(JsonPath.parse(aggregateRows).jsonString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void employeeRowsTrimmedToScope() {
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        String empCookie = login(asUserWithRole("prj_read_emp", "项目域端点员工", "employee"));
        // projects mine scope: 员工不挂任何行裁组 → 键在行空 (0 行合法, 与 contracts 同判)
        assertThat(JsonPath.<List<Object>>read(get("/api/projects", empCookie), "$.data.rows")).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void approvalStaffRowsTrimmedToScope() {
        // V187 前症状钉 (docs/归档/任务计划-app客户项目权限-2026-10-30.md P0): approval_staff 曾种
        // data_scope=1 → role.scope=all 短路 mine 行裁, 审批演示号看见全量项目。V187 改 5 后
        // 与 employee 同判: 不挂归属 → 空行集; 挂 pm → 只见自己项目 (区分「键被拒」与「行裁生效」)。
        String aprName = "项目域端点审批员";
        String aprCookie = login(asUserWithRole("prj_read_apr", aprName, "approval_staff"));
        assertThat(JsonPath.<List<Object>>read(get("/api/projects", aprCookie), "$.data.rows")).isEmpty();
        long custId = insertCustomerRef("EP-PRJ-C3", "审批员档客户全称", "审批员档简称");
        jdbc.update("""
                insert into prj_project (code, name, status, customer_id, pm, pms, biz_owners, biz_owner, start_on)
                values (?, ?, 1, ?, ?, '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员', current_date)
                """, "EP-PRJ-APR", "审批员档项目", custId, aprName);
        // ADR 0027: 无 project.tab.* 页签点时不放行; 授 act:project.tab.pm 后只见自己负责项目
        assertThat(JsonPath.<List<Object>>read(get("/api/projects", aprCookie), "$.data.rows")).isEmpty();
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id, '{"base":"employee","points":["act:project.tab.pm"]}'::jsonb
                from sys_role r where r.role_key = 'approval_staff'
                on conflict (biz_object, biz_id) do update set data = excluded.data, deleted = false
                """);
        try {
            List<Map<String, Object>> rows = JsonPath.parse(get("/api/projects", aprCookie)).read("$.data.rows");
            assertThat(rows).extracting(r -> r.get("id")).containsExactly("EP-PRJ-APR");
        } finally {
            jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                    + "and biz_id in (select id from sys_role where role_key = 'approval_staff')");
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void nestedPricingRowsFollowSameFieldAcl() {
        // 2026-10-31 权限验收 F2 定案「顶层与计价行走同一条规则」: 嵌套 ProjectPricingLineView
        // 与顶层共用 projects 读键, 逐字段解析 —— pm 基线 ap=VISIBLE / ar 登记默认 HIDE, 两条
        // 在嵌套行上也必须同时成立 (曾疑「覆盖行不作用于嵌套」, 实为各角色基线不同, 此处钉死)。
        long custId = insertCustomerRef("EP-PRJ-C4", "计价档客户全称", "计价档简称");
        String pmName = "项目域端点计价pm";
        String pmUser = asUserWithRole("prj_read_price_pm", pmName, "pm");
        Long projectId = jdbc.queryForObject("""
                insert into prj_project (code, name, status, customer_id, pm, pms, biz_owners, biz_owner, start_on)
                values (?, ?, 1, ?, ?, '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员', current_date)
                returning id
                """, Long.class, "EP-PRJ-PRICE", "计价档项目", custId, pmName);
        jdbc.update("""
                insert into prj_pricing (project_id, data_type, unit, stage, est_qty, ap_price, ar_price)
                values (?, '图文', '张', '标注', 10, 100, 200)
                """, projectId);

        Map<String, Object> pmRow = JsonPath.<List<Map<String, Object>>>read(
                        get("/api/projects", login(pmUser)), "$.data.rows").stream()
                .filter(r -> "EP-PRJ-PRICE".equals(r.get("id"))).findFirst().orElseThrow();
        List<Map<String, Object>> pmPricing = (List<Map<String, Object>>) pmRow.get("pricing");
        assertThat(pmPricing).hasSize(1);
        assertThat(pmPricing.get(0)).containsKey("ap");
        assertThat(pmPricing.get(0)).doesNotContainKey("ar");

        Map<String, Object> adminRow = JsonPath.<List<Map<String, Object>>>read(
                        get("/api/projects", cookie), "$.data.rows").stream()
                .filter(r -> "EP-PRJ-PRICE".equals(r.get("id"))).findFirst().orElseThrow();
        List<Map<String, Object>> adminPricing = (List<Map<String, Object>>) adminRow.get("pricing");
        assertThat(adminPricing.get(0)).containsKeys("ap", "ar");
    }

    // ---------- 夹具 ----------

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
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
                    """, username, nickname, passwordEncoder.encode("ProjRead123"));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private String login(String username) {
        return loginSession(username, "ProjRead123");
    }
}
