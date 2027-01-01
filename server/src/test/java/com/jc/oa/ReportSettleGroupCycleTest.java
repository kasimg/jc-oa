package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 日报结算 V487 按考勤组独立 + 保密区排班制组 21~20 周期:
 * 组月视图带周期窗口/按组隔离重算确认; 周期结束次日可确认 (不等自然月结束).
 */
class ReportSettleGroupCycleTest extends OaIntegrationTest {

    private static final String PASSWORD = "RsgFlow123";
    private static final String ADMIN = "rsg_admin";
    private static final String RECALC = "/api/work-report/settle/recalc";
    private static final String CONFIRM = "/api/work-report/settle/confirm";

    private String adminCookie;
    private long groupA;
    private long groupB;
    private long empA;
    private long empB;
    private String startMonth;
    private List<Map<String, Object>> holidays;

    @BeforeEach
    void setUp() {
        cleanTables("report_settle_adjust_log", "report_settle_row", "report_settle_month",
                "work_report", "hros_att_schedule", "hros_att_group_member", "hros_att_group",
                "hros_att_group_month", "hros_att_shift", "hros_sal_monthly");
        jdbc.update("delete from hros_employee where emp_name like 'rsg\\_%'");
        holidays = jdbc.queryForList("select holiday_date, day_type, name from hros_holiday "
                + "where holiday_date between '2026-11-01' and '2026-12-31' and deleted = false");
        startMonth = jdbc.queryForObject("select config_value from sys_config "
                + "where config_key = 'report.settle_start_month'", String.class);
        jdbc.update("delete from hros_holiday where holiday_date between '2026-11-01' and '2026-12-31'");
        jdbc.update("update sys_config set config_value = '2026-01' "
                + "where config_key = 'report.settle_start_month'");
        ensureUser(ADMIN, "结算周期管理员", PASSWORD);
        grantAdminRole(ADMIN);
        adminCookie = loginSession(ADMIN, PASSWORD);
        cookie = adminCookie;
        long confDept = idOf("select id from hros_department where deleted = false "
                + "and name = '镇江保密区' order by id limit 1");
        long work = insertShift("rsg_work", 1);
        long rest = insertRestShift("rsg_rest");
        groupA = insertGroup("rsg_A", work);
        groupB = insertGroup("rsg_B", work);
        empA = insertEmployee("rsg_甲", "rsg_u1", confDept);
        empB = insertEmployee("rsg_乙", "rsg_u2", confDept);
        jdbc.update("insert into hros_att_group_member (group_id, employee_id) values (?, ?)",
                groupA, empA);
        jdbc.update("insert into hros_att_group_member (group_id, employee_id) values (?, ?)",
                groupB, empB);
        insertSchedules(groupA, empA, work, rest);
        insertSchedules(groupB, empB, work, rest);
        insertReports(empA);
        insertReports(empB);
    }

    @AfterEach
    void restoreSeeds() {
        cleanTables("report_settle_adjust_log", "report_settle_row", "report_settle_month",
                "work_report", "hros_att_schedule", "hros_att_group_member", "hros_att_group",
                "hros_att_group_month", "hros_att_shift", "hros_sal_monthly");
        jdbc.update("delete from hros_employee where emp_name like 'rsg\\_%'");
        jdbc.update("delete from hros_holiday where holiday_date between '2026-11-01' and '2026-12-31'");
        for (Map<String, Object> row : holidays) {
            jdbc.update("insert into hros_holiday (holiday_date, day_type, name) values (?, ?, ?)",
                    row.get("holiday_date"), row.get("day_type"), row.get("name"));
        }
        jdbc.update("update sys_config set config_value = ? where config_key = 'report.settle_start_month'",
                startMonth);
    }

    @Test
    @DisplayName("特殊周期: 组月视图 11/21~12/20; 周期结束前只预览, 12/21 即可确认")
    void specialCycleConfirmTiming() {
        OaTime.pinForTest(LocalDateTime.of(2026, 12, 20, 10, 0));
        try {
            String read = get(readUrl(groupA));
            assertThat(code(read)).isEqualTo("OK");
            assertViewWindow(read, groupA, "rsg_A");
            assertThat(JsonPath.<Boolean>read(read, "$.data.rows[0].currentMonth")).isTrue();

            String recalc = post(RECALC, period(groupA, 2026, 12));
            assertThat(code(recalc)).isEqualTo("OK");
            Map<String, Object> row = firstRow(recalc);
            assertThat(row.get("shouldDays")).isEqualTo(20);
            assertThat(row.get("onTimeDays")).isEqualTo(20);
            assertThat(code(post(CONFIRM, period(groupA, 2026, 12))))
                    .isEqualTo("REPORT-1011");

            OaTime.pinForTest(LocalDateTime.of(2026, 12, 21, 10, 0));
            assertThat(code(post(CONFIRM, period(groupA, 2026, 12)))).isEqualTo("OK");
            assertThat(JsonPath.<Integer>read(get(readUrl(groupA)),
                    "$.data.rows[0].status")).isEqualTo(1);
        } finally {
            OaTime.pinForTest(null);
        }
    }

    @Test
    @DisplayName("按组独立: A 重算确认不影响 B; 缺考勤组/查无组拒 REPORT-1026/1027")
    void groupIsolationAndRequiredGroup() {
        assertThat(code(get("/api/report-settle?year=2026&month=12"))).isEqualTo("REPORT-1026");
        assertThat(code(get("/api/report-settle?year=2026&month=12&groupId=99999999")))
                .isEqualTo("REPORT-1027");
        assertThat(code(post(RECALC, period(groupA, 2026, 12)))).isEqualTo("OK");
        String readB = get(readUrl(groupB));
        assertThat(code(readB)).isEqualTo("OK");
        assertThat(JsonPath.<List<Object>>read(readB, "$.data.rows[0].rows")).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from report_settle_month "
                + "where stat_year = 2026 and stat_month = 12 and deleted = false", Integer.class))
                .isEqualTo(1);
        assertThat(code(post(RECALC, period(groupB, 2026, 12)))).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select count(*) from report_settle_month "
                + "where stat_year = 2026 and stat_month = 12 and deleted = false", Integer.class))
                .isEqualTo(2);
    }

    private static void assertViewWindow(String read, long groupId, String groupName) {
        assertThat(String.valueOf((Object) JsonPath.read(read, "$.data.rows[0].groupId")))
                .isEqualTo(String.valueOf(groupId));
        assertThat(JsonPath.<String>read(read, "$.data.rows[0].groupName")).isEqualTo(groupName);
        assertThat(JsonPath.<String>read(read, "$.data.rows[0].periodStart"))
                .isEqualTo("2026-11-21");
        assertThat(JsonPath.<String>read(read, "$.data.rows[0].periodEnd"))
                .isEqualTo("2026-12-20");
    }

    private String readUrl(long groupId) {
        return "/api/report-settle?year=2026&month=12&groupId=" + groupId;
    }

    private static Map<String, Object> period(long groupId, int year, int month) {
        return Map.of("groupId", String.valueOf(groupId), "year", year, "month", month);
    }

    private long idOf(String sql) {
        Long id = jdbc.queryForObject(sql, Long.class);
        assertThat(id).isNotNull();
        return id;
    }

    private long insertGroup(String name, long shiftId) {
        return jdbc.queryForObject("""
                insert into hros_att_group (name, workdays, attendance_type, shift_id, enabled)
                values (?, 31, 2, ?, true) returning id
                """, Long.class, name, shiftId);
    }

    private long insertEmployee(String empName, String username, long deptId) {
        Long userId = ensureUser(username, empName, PASSWORD);
        return jdbc.queryForObject("""
                insert into hros_employee (emp_no, emp_name, sex, work_status, hire_date,
                    sys_user_id, department_id)
                values (?, ?, 1, 1, '2026-01-01', ?, ?) returning id
                """, Long.class, empName.toUpperCase(), empName, userId, deptId);
    }

    private void insertSchedules(long groupId, long empId, long work, long rest) {
        for (LocalDate date = LocalDate.of(2026, 11, 21);
                !date.isAfter(LocalDate.of(2026, 12, 21)); date = date.plusDays(1)) {
            boolean isWork = date.getDayOfWeek().getValue() <= 5;
            jdbc.update("insert into hros_att_schedule (employee_id, work_date, shift_id, group_id, source) "
                    + "values (?, ?, ?, ?, 1)", empId, date, isWork ? work : rest, groupId);
        }
    }

    private void insertReports(long empId) {
        long userId = jdbc.queryForObject(
                "select sys_user_id from hros_employee where id = ?", Long.class, empId);
        String name = jdbc.queryForObject(
                "select emp_name from hros_employee where id = ?", String.class, empId);
        for (LocalDate date = LocalDate.of(2026, 11, 21);
                !date.isAfter(LocalDate.of(2026, 12, 20)); date = date.plusDays(1)) {
            if (date.getDayOfWeek().getValue() > 5) {
                continue;
            }
            jdbc.update("""
                    insert into work_report (reporter_user_id, reporter_name, period_date, content,
                                             receivers, created_at)
                    values (?, ?, ?, '{"today":"x","plan":"","others":""}'::jsonb,
                            '[]'::jsonb, ?)
                    """, userId, name, date, date.atTime(9, 0));
        }
    }

    private long insertShift(String name, int type) {
        return jdbc.queryForObject("""
                insert into hros_att_shift (name, shift_type, work_start, work_end,
                                           rest_start, rest_end, work_hours)
                values (?, ?, '09:00', '18:00', '12:00', '13:00', 8) returning id
                """, Long.class, name, type);
    }

    private long insertRestShift(String name) {
        return jdbc.queryForObject("""
                insert into hros_att_shift (name, shift_type, work_start, work_end, work_hours)
                values (?, 2, '00:00', '00:01', 0) returning id
                """, Long.class, name);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> firstRow(String json) {
        List<Map<String, Object>> rows = JsonPath.parse(json).read("$.data.rows[*]");
        assertThat(rows).isNotEmpty();
        return rows.get(0);
    }
}