package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceLogMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 假种人事维护 (2026-12-23) 集成验收:
 * ① 删除白名单仅 9/10/11/12/14 (ATT-1119) + 删除后码位复用; ② 名称未删全局唯一 (ATT-1118);
 * ③ 全引用保护 (ATT-1120): 请假单顶层/自定义 ctrls、余额/流水、日结、月报 breakdown、方案、
 *    审批路由/流程条件; ④ HR 获 attendance.leave.manage + attendance.balance.edit, 无点角色 403。
 * 测试库无 auth seed 载体行, 权限走 main V339 sys_menu/sys_role_menu 若依轨; 每例后还原假种字典与引用桩。
 */
class AttendanceLeaveTypeManageFlowTest extends AttendanceTestSupport {

    private static final long REF_USER_ID = 999_999_999L;
    private static final String ROUTE_NAME = "LEAVE-REF-TEST-ROUTE";
    private static final String FLOW_NAME = "LEAVE-REF-TEST-FLOW";
    private static final String SCHEMA_NAME = "LEAVE-REF-TEST-SCHEMA";
    private static final String HR_USER = "leave_hr_test";
    private static final String HR_PASSWORD = "HrLeave123";

    private final Map<Integer, Map<String, Object>> originalTypes = new LinkedHashMap<>();
    private final List<Long> hrBalanceEmpIds = new ArrayList<>();

    @Autowired
    private AttendanceLeaveBalanceLogMapper balanceLogMapper;

    @BeforeEach
    void snapshotTypes() {
        originalTypes.clear();
        for (int code : List.of(9, 10, 11, 12, 14)) {
            originalTypes.put(code, jdbc.queryForMap("""
                    select id, code, name, has_salary, has_balance, unit, color, sort_order,
                           is_default, enabled, created_by, created_at, updated_by, updated_at, min_minutes
                      from hros_leave_type
                     where code = ? and deleted = false
                     order by id limit 1
                    """, code));
        }
    }

    @AfterEach
    void restoreFixtures() {
        jdbc.update("delete from hros_approval_form where applicant_user_id = ?", REF_USER_ID);
        jdbc.update("delete from hros_leave_balance where employee_id = ?", REF_USER_ID);
        jdbc.update("delete from hros_att_daily where employee_id = ?", REF_USER_ID);
        jdbc.update("delete from hros_att_monthly where employee_id = ?", REF_USER_ID);
        jdbc.update("delete from hros_leave_schema where name = ?", SCHEMA_NAME);
        jdbc.update("delete from hros_approval_route where name = ?", ROUTE_NAME);
        jdbc.update("delete from hros_approval_flow_def where name = ?", FLOW_NAME);
        jdbc.update("""
                delete from sys_field_data where biz_object = 'sysadmin.role'
                  and biz_id = (select id from sys_role where role_key = 'hr' and deleted = false)
                """);
        softDeleteLogs(REF_USER_ID);
        for (Long empId : hrBalanceEmpIds) {
            jdbc.update("delete from hros_leave_balance where employee_id = ?", empId);
            softDeleteLogs(empId);
        }
        hrBalanceEmpIds.clear();
        for (Map.Entry<Integer, Map<String, Object>> entry : originalTypes.entrySet()) {
            restoreType(entry.getKey(), entry.getValue());
        }
        jdbc.execute("select setval(pg_get_serial_sequence('hros_leave_type','id'), "
                + "greatest((select coalesce(max(id), 0) from hros_leave_type), 1))");
    }

    @Test
    @DisplayName("删除白名单: 非白名单拒 ATT-1119; 白名单 9 可删可复用; 名称全局唯一 ATT-1118")
    void deleteWhitelistAndReuseAndUniqueName() {
        String nonWhitelist = post("/api/attendance/leave-type/delete", Map.of("code", 1));
        assertThat(code(nonWhitelist)).isEqualTo("ATT-1119");
        assertThat(message(nonWhitelist)).contains("事假");

        assertOk(post("/api/attendance/leave-type/delete", Map.of("code", 9)));
        assertThat(typeRow(9)).isNull();

        assertOk(post("/api/attendance/leave-type/save", saveBody(9, "测试路途假")));
        assertThat(String.valueOf(typeRow(9).get("name"))).isEqualTo("测试路途假");
        assertOk(post("/api/attendance/leave-type/save", saveBody(9, "测试路途假")));

        String dup = post("/api/attendance/leave-type/save", saveBody(10, "病假"));
        assertThat(code(dup)).isEqualTo("ATT-1118");
        assertThat(message(dup)).contains("病假");
    }

    @Test
    @DisplayName("码位复用后: 假期方案显示现字典新名, 不残留已删除的旧假种名")
    void reusedCodeSchemaUsesCurrentDictionaryName() {
        assertOk(post("/api/attendance/leave-type/delete", Map.of("code", 9)));
        Map<String, Object> typeBody = new LinkedHashMap<>(saveBody(9, "测试复用假种"));
        typeBody.put("hasBalance", true);
        assertOk(post("/api/attendance/leave-type/save", typeBody));
        long empId = employeeNamed(null, "复用测试员工");
        hrBalanceEmpIds.add(empId);
        Map<String, Object> schemaBody = new LinkedHashMap<>();
        schemaBody.put("leaveType", 9);
        schemaBody.put("name", "复用测试方案");
        schemaBody.put("expiryMode", 3);
        schemaBody.put("autoGrant", false);
        schemaBody.put("seniorityTiers", "[]");
        schemaBody.put("employeeIds", List.of(String.valueOf(empId)));
        schemaBody.put("startDate", "2027-01-01");
        schemaBody.put("endDate", "2027-12-31");
        schemaBody.put("yearDays", "[{\"year\":2027,\"days\":5}]");
        schemaBody.put("priority", 100);
        schemaBody.put("enabled", true);
        String saved = post("/api/attendance/leave-schema/save", schemaBody);
        assertOk(saved);
        assertThat(JsonPath.<String>read(saved, "$.data.leaveTypeText")).isEqualTo("测试复用假种");
        long schemaId = Long.parseLong(dataValue(saved, "id"));
        try {
            Map<String, Object> row = rows(get("/api/attendance/leave-schemas")).stream()
                    .filter(r -> "9".equals(String.valueOf(r.get("leaveType"))))
                    .findFirst().orElseThrow();
            assertThat(String.valueOf(row.get("leaveTypeText"))).isEqualTo("测试复用假种");
        } finally {
            jdbc.update("delete from hros_leave_schema where id = ?", schemaId);
        }
    }

    @Test
    @DisplayName("引用保护·请假单: 顶层 leave_type 与自定义 ext.ctrls 都禁删 ATT-1120")
    void deleteBlockedByLeaveForms() {
        jdbc.update("insert into hros_approval_form (form_type, applicant_user_id, leave_type) "
                + "values (9, ?, 10)", REF_USER_ID);
        jdbc.update("insert into hros_approval_form (form_type, applicant_user_id, ext) "
                + "values (9, ?, ?::jsonb)", REF_USER_ID,
                "{\"ctrls\":[{\"k\":\"leaveType\",\"v\":\"9\"}]}");

        String top = post("/api/attendance/leave-type/delete", Map.of("code", 10));
        assertThat(code(top)).isEqualTo("ATT-1120");
        assertThat(message(top)).contains("请假单");
        String custom = post("/api/attendance/leave-type/delete", Map.of("code", 9));
        assertThat(code(custom)).isEqualTo("ATT-1120");
        assertThat(message(custom)).contains("请假单");
    }

    @Test
    @DisplayName("引用保护·审批配置: 路由 leave_types 与流程树 leaveType 条件都禁删")
    void deleteBlockedByApprovalConfig() {
        jdbc.update("""
                insert into hros_approval_route (form_type, name, priority, leave_types, nodes, enabled)
                values (9, ?, 1, '["11"]'::jsonb, '[]'::jsonb, true)
                """, ROUTE_NAME);
        jdbc.update("""
                insert into hros_approval_flow_def (form_type, name, tree, enabled, def_kind)
                values (9, ?, '[
                  {"kind":"branch","branches":[{"conditions":[{"dim":"leaveType","values":["11"]}]}]}
                ]'::jsonb, true, 2)
                """, FLOW_NAME);

        String blocked = post("/api/attendance/leave-type/delete", Map.of("code", 11));
        assertThat(code(blocked)).isEqualTo("ATT-1120");
        assertThat(message(blocked)).contains("审批路由").contains("审批流程");
    }

    @Test
    @DisplayName("引用保护·考勤域: 余额/日结/月报 breakdown/假期方案都计入禁删类别")
    void deleteBlockedByAttendanceData() {
        jdbc.update("insert into hros_leave_balance (employee_id, leave_type, stat_year, granted_days) "
                + "values (?, 14, 2026, 1)", REF_USER_ID);
        jdbc.update("insert into hros_att_daily (employee_id, group_id, work_date, status, leave_type) "
                + "values (?, 0, DATE '2026-01-05', 6, 14)", REF_USER_ID);
        jdbc.update("insert into hros_att_monthly (employee_id, stat_year, stat_month, leave_breakdown) "
                + "values (?, 2026, 1, '[{\"type\":14,\"minutes\":60,\"days\":1}]'::jsonb)", REF_USER_ID);
        jdbc.update("insert into hros_leave_schema (leave_type, name) values (14, ?)", SCHEMA_NAME);

        String blocked = post("/api/attendance/leave-type/delete", Map.of("code", 14));
        assertThat(code(blocked)).isEqualTo("ATT-1120");
        assertThat(message(blocked))
                .contains("假期余额").contains("考勤日结").contains("考勤月报").contains("假期方案");
    }

    @Test
    @DisplayName("引用保护·余额流水: 流水行引用即禁删 ATT-1120")
    void deleteBlockedByBalanceLog() {
        jdbc.update("insert into hros_leave_balance_log "
                + "(employee_id, leave_type, stat_year, change_type, days) values (?, 12, 2026, 1, 1)",
                REF_USER_ID);
        String blocked = post("/api/attendance/leave-type/delete", Map.of("code", 12));
        assertThat(code(blocked)).isEqualTo("ATT-1120");
        assertThat(message(blocked)).contains("余额流水");
    }

    @Test
    @DisplayName("权限: HR 可改名/删假种/维护余额 (V339 双点); 无点员工写接口 403")
    void hrRoleHasCompleteLeaveManagement() {
        long emp = employee(null);
        String hr = hrSession();
        assertOk(postAs(hr, "/api/attendance/leave-type/save", saveBody(9, "人事改名路途假")));
        assertThat(String.valueOf(typeRow(9).get("name"))).isEqualTo("人事改名路途假");

        assertOk(postAs(hr, "/api/attendance/leave-balance/save", Map.of(
                "employeeId", String.valueOf(emp), "leaveType", 5, "year", "2026", "grantedDays", 1)));
        hrBalanceEmpIds.add(emp);

        assertOk(postAs(hr, "/api/attendance/leave-type/delete", Map.of("code", 9)));
        assertThat(typeRow(9)).isNull();

        String staff = account(null);
        ResponseEntity<String> denied = rawPost(staff, "/api/attendance/leave-type/save",
                saveBody(9, "无权改名"));
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getBody()).contains("AUTH-403");
    }

    // ---------- 夹具 ----------

    private Map<String, Object> saveBody(int code, String name) {
        return Map.of("code", code, "name", name, "hasSalary", true, "hasBalance", false, "unit", 1,
                "sortOrder", 100, "isDefault", false, "enabled", true, "minMinutes", 30);
    }

    private Map<String, Object> typeRow(int code) {
        return rows(get("/api/attendance/leave-types")).stream()
                .filter((row) -> ((Number) row.get("code")).intValue() == code)
                .findFirst().orElse(null);
    }

    private String message(String json) {
        return JsonPath.parse(json).read("$.message", String.class);
    }

    private String hrSession() {
        ensureUser(HR_USER, "假期人事测试账号", HR_PASSWORD);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = 'hr' and not u.deleted and not r.deleted
                on conflict (user_id, role_id) do nothing
                """, HR_USER);
        // 测试库 Flyway-only 无 auth seed 载体行: 照 seed §22(V339) 补 hr 载体点 (act: 形进 /me can 与写闸)
        jdbc.update("""
                delete from sys_field_data where biz_object = 'sysadmin.role'
                  and biz_id = (select id from sys_role where role_key = 'hr' and deleted = false)
                """);
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id,
                       '{"base":"hr","points":["act:attendance.leave.manage","act:attendance.balance.edit"]}'::jsonb
                  from sys_role r where r.role_key = 'hr' and r.deleted = false
                """);
        return loginSession(HR_USER, HR_PASSWORD);
    }

    private ResponseEntity<String> rawPost(String session, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, session);
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }

    private void softDeleteLogs(long employeeId) {
        List<Long> ids = jdbc.queryForList(
                "select id from hros_leave_balance_log where employee_id = ? and deleted = false",
                Long.class, employeeId);
        for (Long id : ids) {
            balanceLogMapper.deleteById(id);
        }
    }

    private void restoreType(int code, Map<String, Object> row) {
        jdbc.update("delete from hros_leave_type where code = ?", code);
        jdbc.update("""
                insert into hros_leave_type (id, code, name, has_salary, has_balance, unit, color,
                    sort_order, is_default, enabled, created_by, created_at, updated_by, updated_at,
                    deleted, min_minutes)
                overriding system value
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, false, ?)
                """, row.get("id"), code, row.get("name"), row.get("has_salary"), row.get("has_balance"),
                row.get("unit"), row.get("color"), row.get("sort_order"), row.get("is_default"),
                row.get("enabled"), row.get("created_by"), row.get("created_at"),
                row.get("updated_by"), row.get("updated_at"), row.get("min_minutes"));
    }
}