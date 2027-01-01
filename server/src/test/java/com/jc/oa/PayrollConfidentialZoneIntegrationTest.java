package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 保密区薪酬管理 V333 集成测试 (grilling 三轮 Q1-Q17 锚点):
 * 区域配置复制 / 部门归属闸 / 全量数据隔离 / 权限守卫 / 考勤组自动判区与混组拦截 / 自助跨区读取。
 */
class PayrollConfidentialZoneIntegrationTest extends OaIntegrationTest {

    private static final String PWD = "ConfSmoke123";
    private static final String HR_USER = "confz_hr";
    private static final String OTHER_USER = "confz_other";
    private static final String EMP_USER = "confz_emp";
    private static final String ADMIN_USER = "confz_admin";
    private static final String HR_ROLE = "confz_hr_role";
    private static final String OTHER_ROLE = "confz_other_role";
    private static final List<String> HR_POINTS = List.of(
            "menu:payroll-confidential", "page:payroll-confidential", "act:payrollConf.view",
            "act:payrollConf.nav.config", "act:payrollConf.nav.monthly", "act:payrollConf.nav.slip",
            "act:payrollConf.nav.report", "act:payrollConf.nav.oplog",
            "act:payrollConf.nav.config.items", "act:payrollConf.nav.config.templates",
            "act:payrollConf.nav.config.settings", "act:payrollConf.nav.config.archives",
            "act:payrollConf.nav.monthly.monthly", "act:payrollConf.nav.monthly.pay",
            "act:payrollConf.nav.monthly.settlements", "act:payrollConf.nav.slip.batches",
            "act:payrollConf.nav.slip.feedbacks", "act:payrollConf.nav.slip.stats",
            "act:payrollConf.archive.edit", "act:payrollConf.group.edit", "act:payrollConf.item.edit",
            "act:payrollConf.monthly.edit", "act:payrollConf.pay.edit", "act:payrollConf.report.export",
            "act:payrollConf.settlement.edit", "act:payrollConf.slip.edit",
            "act:payrollConf.template.edit");

    private String hrSession;
    private String otherSession;
    private String adminSession;
    private String empSession;
    private long hrEmpId;
    private long hrEmp2Id;
    private long normalEmpId;
    private long normalEmp2Id;
    private long confDeptId;
    private long normalDeptId;
    private long confAttGroupId;
    private long confTemplateId;
    private long confBaseItemId;
    private long normalBaseItemId;

    @BeforeEach
    void setUp() {
        cleanup();
        prepareDepartments();
        createRolesAndAccounts();
        loginSessions();
        createEmployeeFixtures();
    }

    private void prepareDepartments() {
        confDeptId = jdbc.queryForObject("select id from hros_department where name = '镇江保密区' "
                + "and deleted = false order by id limit 1", Long.class);
        normalDeptId = jdbc.queryForObject("select id from hros_department where serial_no = 'SEED-TECH' "
                + "and deleted = false order by id limit 1", Long.class);
    }

    private void createRolesAndAccounts() {
        long hrRoleId = role(HR_ROLE, "hr", HR_POINTS);
        long otherRoleId = role(OTHER_ROLE, "employee", List.of());
        bindAccount(HR_USER, "保密区薪酬测试人事", hrRoleId);
        bindAccount(OTHER_USER, "保密区薪酬测试普通角色", otherRoleId);
        ensureUser(EMP_USER, "保密区测试自助员工", PWD);
        long adminId = ensureUser(ADMIN_USER, "保密区薪酬测试管理员", PWD);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = 'admin' on conflict do nothing", adminId);
    }

    private void loginSessions() {
        hrSession = loginSession(HR_USER, PWD);
        otherSession = loginSession(OTHER_USER, PWD);
        adminSession = loginSession(ADMIN_USER, PWD);
        empSession = loginSession(EMP_USER, PWD);
    }

    private void createEmployeeFixtures() {
        hrEmpId = employee("CONFZ-C1", "保密甲", confDeptId);
        hrEmp2Id = employee("CONFZ-C2", "保密丙", confDeptId);
        normalEmpId = employee("CONFZ-N1", "普通乙", normalDeptId);
        normalEmp2Id = employee("CONFZ-N2", "普通丁", normalDeptId);
        jdbc.update("update hros_employee set sys_user_id = (select id from sys_user where username = ?) "
                + "where id = ?", EMP_USER, hrEmpId);
        confAttGroupId = attendanceGroup("CONFZ-ATT-C", List.of(hrEmpId));
        confTemplateId = jdbc.queryForObject("select id from hros_sal_template where zone = 1 "
                + "and name = '标准月度工资表' and deleted = false", Long.class);
        confBaseItemId = jdbc.queryForObject("select id from hros_sal_item where zone = 1 "
                + "and name = '基本工资' and deleted = false", Long.class);
        normalBaseItemId = jdbc.queryForObject("select id from hros_sal_item where zone = 0 "
                + "and name = '基本工资' and deleted = false", Long.class);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("delete from hros_sal_slip_row where employee_id in "
                + "(select id from hros_employee where emp_no like 'CONFZ-%')");
        jdbc.update("delete from hros_sal_slip_batch where zone = 1 and name like 'CONFZ-%'");
        jdbc.update("delete from hros_sal_pay_batch where zone = 1 and name like 'CONFZ-%'");
        jdbc.update("delete from hros_sal_archive where employee_id in "
                + "(select id from hros_employee where emp_no like 'CONFZ-%')");
        jdbc.update("delete from hros_sal_settlement where employee_id in "
                + "(select id from hros_employee where emp_no like 'CONFZ-%')");
        jdbc.update("delete from hros_sal_monthly where employee_id in "
                + "(select id from hros_employee where emp_no like 'CONFZ-%')");
        jdbc.update("delete from hros_sal_group where att_group_id in "
                + "(select id from hros_att_group where name like 'CONFZ-%')");
        jdbc.update("delete from hros_att_group_member where group_id in "
                + "(select id from hros_att_group where name like 'CONFZ-%')");
        jdbc.update("delete from hros_att_group where name like 'CONFZ-%'");
        jdbc.update("delete from hros_employee where emp_no like 'CONFZ-%'");
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username like 'confz_%')");
        jdbc.update("delete from sys_user where username like 'confz_%'");
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key like 'confz_%')");
        jdbc.update("delete from sys_role where role_key like 'confz_%'");
    }

    @Test
    void menuNodeHangsUnderHrPermissionGroup() {
        Long hrGroupId = jdbc.queryForObject("select id from sys_menu where perms = 'grp:G4'", Long.class);
        Long parentId = jdbc.queryForObject(
                "select parent_id from sys_menu where perms = 'menu:payroll-confidential'", Long.class);
        assertThat(parentId).isEqualTo(hrGroupId);
        Integer orderNum = jdbc.queryForObject(
                "select order_num from sys_menu where perms = 'menu:payroll-confidential'", Integer.class);
        Integer maxSiblingOrder = jdbc.queryForObject(
                "select coalesce(max(order_num), 0) from sys_menu "
                        + "where parent_id = ? and perms <> 'menu:payroll-confidential'",
                Integer.class, hrGroupId);
        assertThat(orderNum).isGreaterThan(maxSiblingOrder);
    }

    @Test
    void configCopiedAndZoneGuard() {
        // 只比对迁移预置系统项 (is_system = true), 避免同 fork 前序算薪测试新增的自定义项干扰
        Integer z0Items = jdbc.queryForObject(
                "select count(*) from hros_sal_item where zone = 0 and is_system = true and deleted = false",
                Integer.class);
        Integer z1Items = jdbc.queryForObject(
                "select count(*) from hros_sal_item where zone = 1 and is_system = true and deleted = false",
                Integer.class);
        assertThat(z1Items).isEqualTo(z0Items).isGreaterThan(0);
        List<Long> tplItemIds = jdbc.queryForList("select (e #>> '{}')::bigint from hros_sal_template t, "
                + "jsonb_array_elements(t.item_ids) e where t.id = ?", Long.class, confTemplateId);
        for (Long itemId : tplItemIds) {
            assertThat(jdbc.queryForObject("select count(*) from hros_sal_item where id = ? and zone = 1",
                    Integer.class, itemId)).isEqualTo(1);
        }
        assertThat(jdbc.queryForObject("select count(*) from hros_sal_archive where zone = 1", Integer.class)).isZero();

        assertThat(code(postAs(adminSession, "/api/payroll/archive/save",
                archiveBody(normalEmpId, normalBaseItemId)))).isEqualTo("OK");
        assertThat(code(postAs(adminSession, "/api/payroll/archive/save",
                archiveBody(hrEmpId, normalBaseItemId)))).isEqualTo("SAL-1138");
        assertThat(code(postAs(hrSession, "/api/payroll-confidential/archive/save",
                archiveBody(hrEmpId, confBaseItemId)))).isEqualTo("OK");
        assertThat(code(postAs(hrSession, "/api/payroll-confidential/archive/save",
                archiveBody(normalEmpId, confBaseItemId)))).isEqualTo("SAL-1137");
        assertThat(exchangeStatus(hrSession, HttpMethod.POST, "/api/payroll/archive/save",
                archiveBody(hrEmpId, normalBaseItemId))).isEqualTo(403);
        assertThat(jdbc.queryForObject("select zone from hros_sal_archive where employee_id = ? and deleted = false",
                Integer.class, hrEmpId)).isEqualTo(1);
    }

    @Test
    void readIsolationAndPermissionGuard() {
        postAs(adminSession, "/api/payroll/archive/save", archiveBody(normalEmpId, normalBaseItemId));
        postAs(hrSession, "/api/payroll-confidential/archive/save", archiveBody(hrEmpId, confBaseItemId));

        assertThat(getAs(adminSession, "/api/payroll/archives?page=1&size=20"))
                .contains("普通乙").doesNotContain("保密甲");
        assertThat(getAs(hrSession, "/api/payroll-confidential/archives?page=1&size=20"))
                .contains("保密甲").doesNotContain("普通乙");
        assertThat(exchangeStatus(otherSession, HttpMethod.GET, "/api/payroll-confidential/items", null))
                .isEqualTo(403);
        assertThat(exchangeStatus(adminSession, HttpMethod.GET, "/api/payroll-confidential/items", null))
                .isEqualTo(200);
        assertThat(code(getAs(hrSession, "/api/payroll-confidential/items"))).isEqualTo("OK");
    }

    @Test
    void attendanceGroupAutoZoneAndMixedBlock() {
        assertThat(code(postAs(hrSession, "/api/payroll-confidential/group/save", Map.of(
                "attendanceGroupId", String.valueOf(confAttGroupId), "payDay", 15,
                "templateId", String.valueOf(confTemplateId))))).isEqualTo("OK");
        assertThat(code(postAs(adminSession, "/api/payroll/group/save", Map.of(
                "attendanceGroupId", String.valueOf(confAttGroupId), "payDay", 15,
                "templateId", String.valueOf(confTemplateId))))).isEqualTo("SAL-1139");
        assertThat(getAs(adminSession, "/api/payroll/groups/options")).doesNotContain("CONFZ-ATT-C");
        assertThat(getAs(hrSession, "/api/payroll-confidential/groups/options")).contains("CONFZ-ATT-C");
        // 排班制组 (attendanceType=2): 保密区候选可见 (月度计薪单可选), 管理区不可见
        jdbc.update("update hros_att_group set attendance_type = 2 where id = ?", confAttGroupId);
        assertThat(getAs(hrSession, "/api/payroll-confidential/groups/options")).contains("CONFZ-ATT-C");
        assertThat(getAs(adminSession, "/api/payroll/groups/options")).doesNotContain("CONFZ-ATT-C");

        long mixedGroupId = attendanceGroup("CONFZ-ATT-M", List.of(hrEmp2Id, normalEmpId));
        assertThat(code(postAs(hrSession, "/api/payroll-confidential/group/save", Map.of(
                "attendanceGroupId", String.valueOf(mixedGroupId), "payDay", 15,
                "templateId", String.valueOf(confTemplateId))))).isEqualTo("SAL-1140");
        assertThat(code(postAs(adminSession, "/api/attendance/member/bind", Map.of(
                "groupId", String.valueOf(confAttGroupId),
                "employeeIds", List.of(String.valueOf(normalEmp2Id)))))).isEqualTo("ATT-1117");
    }

    @Test
    void selfServiceCrossZone() {
        long batchId = jdbc.queryForObject("insert into hros_sal_slip_batch "
                + "(name, stat_year, stat_month, status, slip_count, zone) "
                + "values ('CONFZ-BATCH', 2026, 2, 2, 1, 1) returning id", Long.class);
        jdbc.update("insert into hros_sal_slip_row (batch_id, employee_id, zone, gross_amount, "
                + "tax_amount, net_amount, item_values) values (?, ?, 1, 100, 5, 95, '[]'::jsonb)",
                batchId, hrEmpId);
        String selfSlips = getAs(empSession, "/api/payroll/self/slips");
        assertThat(code(selfSlips)).isEqualTo("OK");
        assertThat(JsonPath.parse(selfSlips).read("$.data.rows.length()", Integer.class)).isEqualTo(1);
    }

    // ---- 夹具 ----

    private long role(String roleKey, String base, List<String> points) {
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset, "
                + "created_at, updated_at) values (?, ?, 950, 1, 0, false, now(), now())", roleKey, roleKey);
        long id = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        String carrier = com.jc.oa.common.base.handler.OaJsonb.write(Map.of("base", base, "points", points));
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data, created_at, updated_at) "
                + "values ('sysadmin.role', ?, ?::jsonb, now(), now())", id, carrier);
        return id;
    }

    private void bindAccount(String username, String nickname, long roleId) {
        long userId = ensureUser(username, nickname, PWD);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
    }

    private long employee(String empNo, String name, long deptId) {
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, department_id, work_status, "
                + "hire_date, probation_months, created_at, updated_at, deleted) "
                + "values (?, ?, 1, ?, 2, ?, 0, now(), now(), false)",
                empNo, name, deptId, java.sql.Date.valueOf(OaTime.today().minusDays(30)));
        return jdbc.queryForObject("select id from hros_employee where emp_no = ?", Long.class, empNo);
    }

    private long attendanceGroup(String name, List<Long> memberIds) {
        jdbc.update("insert into hros_att_group (name, workdays, attendance_type, enabled, deleted) "
                + "values (?, 31, 1, true, false)", name);
        long id = jdbc.queryForObject("select id from hros_att_group where name = ?", Long.class, name);
        for (Long empId : memberIds) {
            jdbc.update("insert into hros_att_group_member (group_id, employee_id) values (?, ?)", id, empId);
        }
        return id;
    }

    private Map<String, Object> archiveBody(long employeeId, long itemId) {
        return Map.of("employeeId", String.valueOf(employeeId), "enableDate", "2026-01-01", "source", 1,
                "items", List.of(Map.of("itemId", String.valueOf(itemId), "amount", 100)),
                "reason", "测试", "remark", "");
    }

    private String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String getAs(String session, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private int exchangeStatus(String session, HttpMethod method, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, method,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        return resp.getStatusCode().value();
    }
}