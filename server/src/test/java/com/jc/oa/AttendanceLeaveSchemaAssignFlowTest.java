package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.hros.attendance.service.AttendanceLeaveAutoGrantRunner;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 年假方案适用范围 (V372, 2026-12-24 拍板) 集成测试:
 * ① 年假方案随 save 同请求落 assign 三维并 GET 回传; 省略三维字段编辑保留原值; 非年假强制置空忽略传入;
 * ② 年假自动配给按三维过滤: 部门含下级子树、角色=直接启用角色、人员=sys_user.id,
 *    已配维度 AND、三维全空 = 全员; 未绑账号员工仅可能命中部门维度 (角色/人员 fail-closed)。
 * 年假方案唯一行取 V207 种子; 范围年份用 2027~2032 避开其它用例的 2026 桶, 例后还原 assign 并清本用例流水。
 */
class AttendanceLeaveSchemaAssignFlowTest extends AttendanceTestSupport {

    @Autowired
    private AttendanceLeaveAutoGrantRunner runner;

    private final List<Long> createdEmployees = new ArrayList<>();
    private final List<Long> createdRoles = new ArrayList<>();
    private final List<Long> createdSchemas = new ArrayList<>();

    private long groupId;
    private long deptBaseOps;
    private long deptCz;
    private long deptOut;

    @BeforeEach
    void setupScopeFixtures() {
        groupId = fixedGroup();
        deptBaseOps = idOf("select id from hros_department where serial_no = 'SEED-BASEOPS' and deleted = false");
        deptCz = idOf("select id from hros_department where serial_no = 'SEED-CZ' and deleted = false");
        deptOut = idOf("select id from hros_department where serial_no = 'SEED-TECH' and deleted = false");
        jdbc.update("update hros_leave_schema set assign = null, auto_grant = true, enabled = true "
                + "where leave_type = 5");
    }

    @AfterEach
    void cleanupScopeFixtures() {
        jdbc.update("update hros_leave_schema set assign = null, auto_grant = true, enabled = true "
                + "where leave_type = 5");
        for (Long schemaId : createdSchemas) {
            jdbc.update("delete from hros_leave_schema where id = ?", schemaId);
        }
        createdSchemas.clear();
        for (Long roleId : createdRoles) {
            jdbc.update("delete from sys_user_role where role_id = ?", roleId);
            jdbc.update("delete from sys_role where id = ?", roleId);
        }
        createdRoles.clear();
        for (Long empId : createdEmployees) {
            jdbc.update("delete from hros_leave_balance where employee_id = ?", empId);
        }
        createdEmployees.clear();
    }

    @Test
    @DisplayName("年假方案 assign 落库/回传/省略保留/非年假强制置空")
    void schemaAssignSaveReadAndNonAnnualForcedEmpty() {
        long roleId = createRole("适用范围角色");
        String saved = saveAnnualScope(List.of(deptBaseOps), List.of(77L), List.of(roleId));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        assertThat(JsonPath.<List<Object>>read(saved, "$.data.assign.deptIds"))
                .containsExactly(String.valueOf(deptBaseOps));
        assertThat(JsonPath.<List<Object>>read(saved, "$.data.assign.userIds")).containsExactly("77");
        assertThat(JsonPath.<List<Object>>read(saved, "$.data.assign.roleIds"))
                .containsExactly(String.valueOf(roleId));

        Map<String, Object> annual = rows(get("/api/attendance/leave-schemas")).stream()
                .filter(r -> "5".equals(String.valueOf(r.get("leaveType"))))
                .findFirst().orElseThrow();
        assertThat(String.valueOf(annual.get("assign"))).contains(String.valueOf(roleId));

        // 旧客户端/省略三维字段的编辑: 保留原适用范围
        Map<String, Object> legacy = annualBody();
        legacy.remove("deptIds");
        legacy.remove("userIds");
        legacy.remove("roleIds");
        assertThat(code(post("/api/attendance/leave-schema/save", legacy))).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select assign::text from hros_leave_schema where leave_type = 5 and deleted = false",
                String.class)).contains(String.valueOf(roleId));

        // 非年假方案: 传入分配被忽略并强制落空三维 (V373 非年假方案须起止日期/员工/年度天数)
        long nonAnnualEmp = subject(deptOut, false, null);
        String nonAnnual = saveNonAnnualScope(6, uniq("非年假方案"), nonAnnualEmp,
                List.of(deptBaseOps), List.of(88L), List.of(roleId));
        assertThat(code(nonAnnual)).as(nonAnnual).isEqualTo("OK");
        assertThat(JsonPath.<List<Object>>read(nonAnnual, "$.data.assign.deptIds")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(nonAnnual, "$.data.assign.userIds")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(nonAnnual, "$.data.assign.roleIds")).isEmpty();
        createdSchemas.add(Long.parseLong(dataValue(nonAnnual, "id")));
    }

    @Test
    @DisplayName("自动配给适用范围: 部门含下级子树; 三维全空 = 全员")
    void autoGrantDeptSubtreeAndEmptyMeansAll() {
        long inParent = subject(deptBaseOps, false, null);
        long inChild = subject(deptCz, false, null);
        long outside = subject(deptOut, false, null);

        assertOk(saveAnnualScope(List.of(deptBaseOps), List.of(), List.of()));
        runner.grantYear(2027);
        assertThat(annualDays(inParent, 2027)).isEqualByComparingTo("5");
        assertThat(annualDays(inChild, 2027)).isEqualByComparingTo("5");
        assertThat(annualDays(outside, 2027)).isEqualByComparingTo("0");

        assertOk(saveAnnualScope(List.of(), List.of(), List.of()));
        runner.grantYear(2028);
        assertThat(annualDays(outside, 2028)).isEqualByComparingTo("5");
    }

    @Test
    @DisplayName("自动配给适用范围: 角色/人员/未绑账号 fail-closed/已配维度 AND")
    void autoGrantRoleUserFailClosedAndAnd() {
        long roleId = createRole("适用范围角色");
        long deptRole = subject(deptBaseOps, true, roleId);
        long otherRole = subject(deptOut, true, roleId);
        long userOnly = subject(deptOut, true, null);
        long noAccount = subject(deptBaseOps, false, null);
        long userUid = userIdOf(userOnly);

        assertOk(saveAnnualScope(List.of(), List.of(), List.of(roleId)));
        runner.grantYear(2029);
        assertThat(annualDays(deptRole, 2029)).isEqualByComparingTo("5");
        assertThat(annualDays(otherRole, 2029)).isEqualByComparingTo("5");
        assertThat(annualDays(userOnly, 2029)).isEqualByComparingTo("0");
        assertThat(annualDays(noAccount, 2029)).isEqualByComparingTo("0");

        assertOk(saveAnnualScope(List.of(), List.of(userUid), List.of()));
        runner.grantYear(2030);
        assertThat(annualDays(userOnly, 2030)).isEqualByComparingTo("5");
        assertThat(annualDays(deptRole, 2030)).isEqualByComparingTo("0");
        assertThat(annualDays(otherRole, 2030)).isEqualByComparingTo("0");
        assertThat(annualDays(noAccount, 2030)).isEqualByComparingTo("0");

        assertOk(saveAnnualScope(List.of(deptBaseOps), List.of(), List.of(roleId)));
        runner.grantYear(2031);
        assertThat(annualDays(deptRole, 2031)).isEqualByComparingTo("5");
        assertThat(annualDays(otherRole, 2031)).isEqualByComparingTo("0");
        assertThat(annualDays(userOnly, 2031)).isEqualByComparingTo("0");
        assertThat(annualDays(noAccount, 2031)).isEqualByComparingTo("0");

        assertOk(saveAnnualScope(List.of(deptOut), List.of(userUid), List.of()));
        runner.grantYear(2032);
        assertThat(annualDays(userOnly, 2032)).isEqualByComparingTo("5");
        assertThat(annualDays(deptRole, 2032)).isEqualByComparingTo("0");
        assertThat(annualDays(otherRole, 2032)).isEqualByComparingTo("0");
    }

    private long createRole(String name) {
        String key = uniq("att_scope_role").replace('-', '_').toLowerCase();
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, deleted) "
                + "values (?, ?, 999, 1, 0, false)", name, key);
        long id = idOf("select id from sys_role where role_key = '" + key + "'");
        createdRoles.add(id);
        return id;
    }

    /** 创建员工并落指定部门 (可建账号 + 配置角色), 返回员工 id */
    private long subject(long deptId, boolean withAccount, Long roleId) {
        long empId = employeeHired(groupId, LocalDate.of(2023, 6, 15));
        moveTo(empId, deptId);
        createdEmployees.add(empId);
        if (withAccount) {
            account(empId);
            if (roleId != null) {
                jdbc.update("""
                        insert into sys_user_role (user_id, role_id) values (?, ?)
                        on conflict (user_id, role_id) do nothing
                        """, userIdOf(empId), roleId);
            }
        }
        return empId;
    }

    private BigDecimal annualDays(long empId, int year) {
        return jdbc.queryForObject(
                "select coalesce(sum(days), 0) from hros_leave_balance_log "
                        + "where deleted = false and employee_id = ? and leave_type = 5 and stat_year = ?",
                BigDecimal.class, empId, year);
    }

    private Map<String, Object> annualBody() {
        long schemaId = idOf("select id from hros_leave_schema where leave_type = 5 and deleted = false");
        Map<String, Object> body = new HashMap<>();
        body.put("id", String.valueOf(schemaId));
        body.put("leaveType", 5);
        body.put("name", "年假方案");
        body.put("expiryMode", 1);
        body.put("autoGrant", true);
        body.put("seniorityTiers",
                "[{\"minYears\":1,\"days\":5},{\"minYears\":10,\"days\":10},{\"minYears\":20,\"days\":15}]");
        body.put("priority", 100);
        body.put("enabled", true);
        return body;
    }

    private String saveAnnualScope(List<Long> deptIds, List<Long> userIds, List<Long> roleIds) {
        Map<String, Object> body = annualBody();
        body.put("deptIds", deptIds);
        body.put("userIds", userIds);
        body.put("roleIds", roleIds);
        return post("/api/attendance/leave-schema/save", body);
    }

    private String saveNonAnnualScope(int leaveType, String name, long employeeId,
            List<Long> deptIds, List<Long> userIds, List<Long> roleIds) {
        Map<String, Object> body = new HashMap<>();
        body.put("leaveType", leaveType);
        body.put("name", name);
        body.put("expiryMode", 3);
        body.put("autoGrant", false);
        body.put("seniorityTiers", "[{\"minYears\":1,\"days\":5}]");
        body.put("employeeIds", List.of(String.valueOf(employeeId)));
        body.put("startDate", "2099-01-01");
        body.put("endDate", "2099-12-31");
        body.put("yearDays", "[{\"year\":2099,\"days\":1}]");
        body.put("priority", 100);
        body.put("enabled", true);
        body.put("deptIds", deptIds);
        body.put("userIds", userIds);
        body.put("roleIds", roleIds);
        return post("/api/attendance/leave-schema/save", body);
    }
}