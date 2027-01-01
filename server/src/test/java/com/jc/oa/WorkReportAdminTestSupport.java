package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 工作汇报管理面集成测试公共夹具 (全员/部门/白名单拆分测试类共用):
 * 测试角色/账号/员工/组织子树造数 + 清理 + HTTP 会话请求助手。
 */
abstract class WorkReportAdminTestSupport extends OaIntegrationTest {

    protected static final String PASSWORD = "WraFlow123";
    protected static final String ROLE_MANAGE = "wra_manage";
    protected static final String ROLE_PLAIN = "wra_plain";
    protected static final String ROLE_WHITELIST_ONLY = "wra_empty";
    protected static final String READ = "/api/work-report";

    protected long deptA;
    protected long deptASub;
    protected long deptB;
    protected long mgrId;
    protected long mgrEmpId;
    protected long granteeId;
    protected long aId;
    protected long aEmpId;
    protected long subId;
    protected long subEmpId;
    protected long bId;
    protected long bEmpId;
    protected long noEmpId;
    protected long resignedEmpId;
    protected String mgrCookie;
    protected String adminCookie;
    protected String granteeCookie;
    protected String aCookie;
    protected String subCookie;
    protected String bCookie;

    @BeforeEach
    void setUp() {
        cleanTables("work_report_log", "work_report_remind", "work_report_receiver_cfg",
                "work_report", "work_report_whitelist");
        jdbc.update("delete from hros_employee where emp_no like 'WRA-%'");
        jdbc.update("delete from hros_department where serial_no like 'WRA-%'");
        ensureRole(ROLE_PLAIN, "汇报管理面普通角色", List.of());
        ensureRole(ROLE_MANAGE, "汇报管理面管理角色", List.of(
                "act:report.viewAll", "act:report.whitelist"));
        long techId = jdbc.queryForObject(
                "select id from hros_department where serial_no = 'SEED-TECH' and deleted = false",
                Long.class);
        deptA = insertDept("WRA-A", "汇报测试A部", techId);
        deptASub = insertDept("WRA-ASUB", "汇报测试A子部", deptA);
        deptB = insertDept("WRA-B", "汇报测试B部", techId);

        mgrId = ensureAccount("wra_mgr", "汇报管理员");
        mgrEmpId = bindEmployee(mgrId, "WRA-wra_mgr", "汇报管理员", deptA, 2);
        mgrCookie = bindRoleAndLogin("wra_mgr", ROLE_MANAGE);
        ensureAccount("wra_admin", "汇报管理员(admin)");
        grantAdminRole("wra_admin");
        adminCookie = loginSession("wra_admin", PASSWORD);
        granteeId = ensureAccount("wra_grantee", "授权员工");
        granteeCookie = bindRoleAndLogin("wra_grantee", ROLE_PLAIN);
        aId = ensureAccount("wra_a", "甲本部门");
        aEmpId = bindEmployee(aId, "WRA-wra_a", "甲本部门", deptA, 2);
        aCookie = bindRoleAndLogin("wra_a", ROLE_PLAIN);
        subId = ensureAccount("wra_sub", "子部门乙");
        subEmpId = bindEmployee(subId, "WRA-wra_sub", "子部门乙", deptASub, 2);
        subCookie = bindRoleAndLogin("wra_sub", ROLE_PLAIN);
        bId = ensureAccount("wra_b", "兄弟部门丙");
        bEmpId = bindEmployee(bId, "WRA-wra_b", "兄弟部门丙", deptB, 2);
        bCookie = bindRoleAndLogin("wra_b", ROLE_PLAIN);
        noEmpId = ensureAccount("wra_noemp", "无档案账号");
        ensureAccount("wra_resigned", "离职员工");
        resignedEmpId = bindEmployee(userIdOf("wra_resigned"), "WRA-wra_resigned", "离职员工", deptA, 4);
        cookie = mgrCookie;
        assertThat(mgrEmpId).isPositive();
    }

    @AfterEach
    void cleanData() {
        OaTime.pinForTest(null);
        cleanTables("work_report_remind", "work_report_whitelist", "work_report_log",
                "work_report_receiver_cfg", "work_report");
        cleanTables("hros_att_group_member", "hros_att_group", "hros_att_schedule");
        jdbc.update("delete from hros_att_shift where name like 'wra\\_%'");
        jdbc.update("delete from hros_employee where emp_no like 'WRA-%'");
        jdbc.update("delete from hros_department where serial_no like 'WRA-%'");
        jdbc.update("delete from sys_user_role where role_id in "
                + "(select id from sys_role where role_key like 'wra_%')");
        jdbc.update("delete from sys_role_menu where role_id in "
                + "(select id from sys_role where role_key like 'wra_%')");
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key like 'wra_%')");
        jdbc.update("delete from sys_role where role_key like 'wra_%'");
    }

    protected long insertDept(String serialNo, String name, long parentId) {
        return jdbc.queryForObject("""
                insert into hros_department (parent_id, name, serial_no, category, sort)
                values (?, ?, ?, 2, 0) returning id
                """, Long.class, parentId, name, serialNo);
    }

    protected long ensureAccount(String username, String nickname) {
        List<Long> ids = jdbc.queryForList(
                "select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode(PASSWORD));
        } else {
            jdbc.update("update sys_user set nickname = ?, status = 0, deleted = false where id = ?",
                    nickname, ids.get(0));
        }
        return userIdOf(username);
    }

    protected long bindEmployee(long userId, String empNo, String empName, long deptId,
            int workStatus) {
        return jdbc.queryForObject("""
                insert into hros_employee (emp_no, emp_name, sex, mobile, department_id, work_status,
                    hire_date, sys_user_id, created_at, updated_at)
                values (?, ?, 1, ?, ?, ?, DATE '2026-01-01', ?, now(), now())
                returning id
                """, Long.class, empNo, empName, "139" + (10000000 + userId),
                deptId, workStatus, userId);
    }

    protected void ensureRole(String roleKey, String name, List<String> acts) {
        Integer count = jdbc.queryForObject(
                "select count(*) from sys_role where role_key = ?", Integer.class, roleKey);
        if (count == null || count == 0) {
            jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                    + "values (?, ?, 999, 1, 0, false)", name, roleKey);
        }
        Long roleId = jdbc.queryForObject(
                "select id from sys_role where role_key = ?", Long.class, roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id = ?", roleId);
        String points = acts.stream().map(a -> "\"" + a + "\"")
                .reduce((a, b) -> a + "," + b).orElse("");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('sysadmin.role', ?, ('{"base":"employee","points":[%s]}'::jsonb))
                """.formatted(points), roleId);
    }

    protected void insertPresetRole(String roleKey, String name) {
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 999, 1, 0, true)", name, roleKey);
    }

    /** admin 调 role-points 配角色点集/部门范围; deptIds 传 null = 不提交 (后端保留原配置) */
    protected String saveRolePointsAsAdmin(String code, List<String> points, List<String> deptIds) {
        Map<String, Object> body = deptIds == null
                ? Map.of("code", code, "points", points)
                : Map.of("code", code, "points", points, "reportDeptIds", deptIds);
        return postAs(adminCookie, "/api/sysadmin/role-points", body);
    }

    protected String bindRoleAndLogin(String username, String roleKey) {
        long userId = userIdOf(username);
        long roleId = jdbc.queryForObject(
                "select id from sys_role where role_key = ?", Long.class, roleKey);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return loginSession(username, PASSWORD);
    }

    protected long userIdOf(String username) {
        return jdbc.queryForObject(
                "select id from sys_user where username = ?", Long.class, username);
    }

    protected void insertReport(long userId, String name, LocalDate period, String today) {
        jdbc.update("""
                insert into work_report (reporter_user_id, reporter_name, period_date, content,
                    receivers, created_at, updated_at)
                values (?, ?, ?, ?::jsonb, '[]'::jsonb, now(), now())
                """, userId, name, period,
                "{\"today\":\"" + today + "\",\"plan\":\"\",\"others\":\"\"}");
    }

    protected long insertFixedGroup(long empId1, long empId2) {
        long shiftId = jdbc.queryForObject("""
                insert into hros_att_shift (name, shift_type, work_start, work_end,
                    rest_start, rest_end, work_hours)
                values ('wra_shift_fixed', 1, '09:00', '18:00', '12:00', '13:00', 8)
                returning id
                """, Long.class);
        long groupId = jdbc.queryForObject("""
                insert into hros_att_group (name, workdays, attendance_type, shift_id, enabled)
                values ('wra_固定组', 31, 1, ?, true) returning id
                """, Long.class, shiftId);
        jdbc.update("insert into hros_att_group_member (group_id, employee_id) values (?, ?)",
                groupId, empId1);
        jdbc.update("insert into hros_att_group_member (group_id, employee_id) values (?, ?)",
                groupId, empId2);
        return groupId;
    }

    protected String getAs(String session, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected int statusOfPostAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        return resp.getStatusCode().value();
    }
}