package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/** 日报结算全流程集成测试 (真 HTTP + 真 PG): 固定/排班制考勤组 × 按组周期 (V487); 报表直落库. */
class ReportSettleFlowTest extends OaIntegrationTest {
    private static final String PASSWORD = "RstFlow123";
    private static final String ADMIN = "rst_admin";
    private static final String READ = "/api/report-settle?year=2026&month=10";
    private static final String RECALC = "/api/work-report/settle/recalc";
    private static final String CONFIRM = "/api/work-report/settle/confirm";
    private static final String CANCEL = "/api/work-report/settle/cancel-confirm";
    private static final String ADJUST = "/api/work-report/settle/adjust";
    private static final LocalDate OCT_30 = LocalDate.of(2026, 10, 30);
    private static final LocalDate OCT_29 = LocalDate.of(2026, 10, 29);
    private String adminCookie;
    private long employeeId;
    private List<Map<String, Object>> holidays;
    private String startMonth;

    @BeforeEach
    void setUp() {
        cleanTables("report_settle_adjust_log", "report_settle_row", "report_settle_month",
                "work_report", "hros_att_schedule", "hros_att_group_member", "hros_att_group",
                "hros_att_shift", "hros_sal_monthly");
        jdbc.update("delete from hros_employee where emp_name like 'rst\\_%'");
        holidays = jdbc.queryForList("select holiday_date, day_type, name from hros_holiday "
                + "where holiday_date between '2026-10-01' and '2026-12-31' and deleted = false");
        startMonth = jdbc.queryForObject("select config_value from sys_config "
                + "where config_key = 'report.settle_start_month'", String.class);
        jdbc.update("delete from hros_holiday where holiday_date between '2026-10-01' and '2026-12-31'");
        jdbc.update("update sys_config set config_value = '2026-01' "
                + "where config_key = 'report.settle_start_month'");
        ensureUser(ADMIN, "结算管理员", PASSWORD);
        grantAdminRole(ADMIN);
        adminCookie = loginSession(ADMIN, PASSWORD);
        cookie = adminCookie;
        employeeId = insertEmployee("rst_一", "rst_u1");
    }

    @AfterEach
    void restoreSeeds() {
        jdbc.update("delete from hros_holiday where holiday_date between '2026-10-01' and '2026-12-31'");
        for (Map<String, Object> row : holidays) {
            jdbc.update("insert into hros_holiday (holiday_date, day_type, name) values (?, ?, ?)",
                    row.get("holiday_date"), row.get("day_type"), row.get("name"));
        }
        jdbc.update("update sys_config set config_value = ? where config_key = 'report.settle_start_month'",
                startMonth);
    }
    @Test
    @DisplayName("全链: 重算 (21 按时/1 漏交) → 微调 -1 留痕 → 重算不冲 → 确认 → 取消")
    void recalcAdjustConfirmCancel() {
        long groupId = insertFixedGroup(employeeId);
        insertMonthReports(employeeId, OCT_30);

        String recalc = post(RECALC, period(groupId, 2026, 10));
        assertThat(code(recalc)).isEqualTo("OK");
        Map<String, Object> row = firstRow(recalc);
        assertInitialRow(row);
        String rowId = String.valueOf(row.get("rowId"));

        String adjust = post(ADJUST, Map.of("rowId", rowId, "lateDelta", 0,
                "missDelta", -1, "reason", "出差已报备"));
        assertThat(code(adjust)).isEqualTo("OK");
        assertAdjustedRow(firstRow(adjust));
        assertThat(jdbc.queryForObject(
                "select count(*) from report_settle_adjust_log where row_id = ?",
                Integer.class, Long.parseLong(rowId))).isEqualTo(1);

        // 重算只重算系统次数, 调整次数不冲
        Map<String, Object> afterRecalc = firstRow(post(RECALC, period(groupId, 2026, 10)));
        assertThat(afterRecalc.get("missCount")).isEqualTo(1);
        assertThat(afterRecalc.get("adjMiss")).isEqualTo(-1);
        assertThat(afterRecalc.get("totalAmount")).isEqualTo("0.00");

        String confirm = post(CONFIRM, period(groupId, 2026, 10));
        assertThat(code(confirm)).isEqualTo("OK");
        assertThat(JsonPath.parse(confirm).read("$.data.confirmed", Boolean.class)).isTrue();
        assertThat(JsonPath.parse(get(readUrl(groupId))).read("$.data.rows[0].status", Integer.class)).isEqualTo(1);
        assertThat(JsonPath.parse(get(readUrl(groupId))).read("$.data.rows[0].startMonth", String.class))
                .isEqualTo("2026-01");

        // 已确认月份拒微调
        assertThat(code(post(ADJUST, Map.of("rowId", rowId, "lateDelta", 1,
                "missDelta", 0, "reason", "补记")))).isEqualTo("REPORT-1013");

        assertThat(code(post(CANCEL, period(groupId, 2026, 10)))).isEqualTo("OK");
        assertThat(JsonPath.parse(get(readUrl(groupId))).read("$.data.rows[0].status", Integer.class)).isEqualTo(0);
    }
    @Test
    @DisplayName("确认前列示: 兜底重算后数字变了/还在放假将记漏交 → 先列名单, ack 后才确认 (D28)")
    void confirmAckLists() {
        long groupId = insertFixedGroup(employeeId);
        insertMonthReports(employeeId, OCT_30);
        // 10-30 12:00 重算: 10-30 那篇窗口未关 → 未到截止, 不计
        OaTime.pinForTest(LocalDateTime.of(2026, 10, 30, 12, 0));
        try {
            Map<String, Object> early = firstRow(post(RECALC, period(groupId, 2026, 10)));
            assertThat(early.get("pendingCount")).isEqualTo(1);
            assertThat(early.get("missCount")).isEqualTo(0);
            // 11-01 确认: 月已结束, 兜底重算把它记为漏交 (还在放假/数字变了)
            OaTime.pinForTest(LocalDateTime.of(2026, 11, 1, 10, 0));
            String first = post(CONFIRM, period(groupId, 2026, 10));
            assertThat(code(first)).isEqualTo("OK");
            assertThat(JsonPath.parse(first).read("$.data.confirmed", Boolean.class)).isFalse();
            assertThat(JsonPath.parse(first).read("$.data.leaveMissNames", List.class))
                    .contains("rst_一");
            assertThat(JsonPath.parse(first).read("$.data.changedNames", List.class))
                    .contains("rst_一");
            // ack 后才生效
            String acked = post(CONFIRM, Map.of("groupId", String.valueOf(groupId),
                    "year", 2026, "month", 10, "ackLeaveMiss", true, "ackChanged", true));
            assertThat(code(acked)).isEqualTo("OK");
            assertThat(JsonPath.parse(acked).read("$.data.confirmed", Boolean.class)).isTrue();
        } finally {
            OaTime.pinForTest(null);
        }
    }
    @Test
    @DisplayName("确认无前列示: 窗口都已判定且数字未变 → 直接确认成功")
    void confirmWithoutWarnings() {
        long groupId = insertFixedGroup(employeeId);
        // 10-29 那篇已交, 10-30 那篇未交: 结算时 D=11-02 已过, 属正常漏交; 放假场景用 10-30 直接测
        insertMonthReports(employeeId, OCT_30);
        post(RECALC, period(groupId, 2026, 10));
        String confirm = post(CONFIRM, period(groupId, 2026, 10));
        assertThat(code(confirm)).isEqualTo("OK");
        // 本月窗口都已判定 (截止日已过), 无前列示 → 直接确认
        assertThat(JsonPath.parse(confirm).read("$.data.confirmed", Boolean.class)).isTrue();
    }
    @Test
    @DisplayName("待排班: 排班制组 X 之后没排班 → 待排班计数, 确认被拒 REPORT-1014")
    void unscheduledBlocksConfirm() {
        long groupId = insertScheduledGroup(employeeId);
        String recalc = post(RECALC, period(groupId, 2026, 10));
        assertThat(code(recalc)).isEqualTo("OK");
        Map<String, Object> row = firstRow(recalc);
        assertThat(row.get("unscheduledCount")).isEqualTo(1);
        String confirm = post(CONFIRM, period(groupId, 2026, 10));
        assertThat(code(confirm)).isEqualTo("REPORT-1014");
        assertThat(JsonPath.parse(confirm).read("$.message", String.class))
                .contains("未判定");
    }
    @Test
    @DisplayName("锁月联动: 月度单已确认锁定 → 取消确认拒 REPORT-1016")
    void cancelRejectedWhenMonthlyLocked() {
        long groupId = insertFixedGroup(employeeId);
        insertMonthReports(employeeId, OCT_30);
        post(RECALC, period(groupId, 2026, 10));
        post(CONFIRM, period(groupId, 2026, 10));
        jdbc.update("insert into hros_sal_monthly (employee_id, stat_year, stat_month, status) "
                + "values (?, 2026, 10, 3)", employeeId);
        long templateId = jdbc.queryForObject("select id from hros_sal_template "
                + "where deleted = false order by id limit 1", Long.class);
        long salaryGroupId = jdbc.queryForObject("""
                insert into hros_sal_group (att_group_id, pay_day, template_id, zone)
                values (?, 15, ?, 0) returning id
                """, Long.class, groupId, templateId);
        jdbc.update("update hros_sal_monthly set group_id = ? where employee_id = ? "
                + "and stat_year = 2026 and stat_month = 10", salaryGroupId, employeeId);
        assertThat(code(post(CANCEL, period(groupId, 2026, 10)))).isEqualTo("REPORT-1016");
    }
    @Test
    @DisplayName("查看点闸: 普通角色无 report.settle.view → REPORT-1019; 早于起算月重算 → REPORT-1012")
    void permissionAndStartMonth() {
        long groupId = insertFixedGroup(employeeId);
        ensureUser("rst_plain", "结算普通", PASSWORD);
        String plain = loginSession("rst_plain", PASSWORD);
        assertThat(code(getAs(plain, readUrl(groupId)))).isEqualTo("REPORT-1019");
        jdbc.update("update sys_config set config_value = '2027-01' "
                + "where config_key = 'report.settle_start_month'");
        assertThat(code(post(RECALC, period(groupId, 2026, 10))))
                .isEqualTo("REPORT-1012");
    }
    private static String readUrl(long groupId) {
        return READ + "&groupId=" + groupId;
    }

    private static Map<String, Object> period(long groupId, int year, int month) {
        return Map.of("groupId", String.valueOf(groupId), "year", year, "month", month);
    }

    // ==== 夹具 ====

    /** 重算首行: 21 按时 / 1 漏交 (10-30) · 20 元 */
    private static void assertInitialRow(Map<String, Object> row) {
        assertThat(row.get("shouldDays")).isEqualTo(22);
        assertThat(row.get("onTimeDays")).isEqualTo(21);
        assertThat(row.get("missCount")).isEqualTo(1);
        assertThat(row.get("missAmount")).isEqualTo("20.00");
        assertThat(row.get("totalAmount")).isEqualTo("20.00");
    }

    /** 微调 -1 后: 结算漏交 0 次 · 0 元 */
    private static void assertAdjustedRow(Map<String, Object> row) {
        assertThat(row.get("adjMiss")).isEqualTo(-1);
        assertThat(row.get("settleMissCount")).isEqualTo(0);
        assertThat(row.get("totalAmount")).isEqualTo("0.00");
    }

    /** 固定班组 (工作日位图 31 = 周一至周五; 无节假日) */
    private long insertFixedGroup(long empId) {
        long shiftId = insertShift("rst_shift_fixed", 1);
        long groupId = jdbc.queryForObject("""
                insert into hros_att_group (name, workdays, attendance_type, shift_id, enabled)
                values ('rst_固定组', 31, 1, ?, true) returning id
                """, Long.class, shiftId);
        jdbc.update("insert into hros_att_group_member (group_id, employee_id) values (?, ?)",
                groupId, empId);
        return groupId;
    }

    /** 排班制组: 10-01~10-30 逐日排班 (工作日=工作班/周末=休息班), 10-31 起不排 (待排班) */
    private long insertScheduledGroup(long empId) {
        long workShift = insertShift("rst_shift_work", 1);
        long restShift = insertRestShift("rst_shift_rest");
        long groupId = jdbc.queryForObject("""
                insert into hros_att_group (name, workdays, attendance_type, shift_id, enabled)
                values ('rst_排班组', 31, 2, ?, true) returning id
                """, Long.class, workShift);
        jdbc.update("insert into hros_att_group_member (group_id, employee_id) values (?, ?)",
                groupId, empId);
        for (LocalDate date = LocalDate.of(2026, 10, 1); !date.isAfter(OCT_30);
                date = date.plusDays(1)) {
            boolean work = date.getDayOfWeek().getValue() <= 5;
            jdbc.update("insert into hros_att_schedule (employee_id, work_date, shift_id, group_id, source) "
                    + "values (?, ?, ?, ?, 1)", empId, date, work ? workShift : restShift, groupId);
        }
        return groupId;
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

    private long insertEmployee(String empName, String username) {
        Long userId = ensureUser(username, empName, PASSWORD);
        return jdbc.queryForObject("""
                insert into hros_employee (emp_name, sex, work_status, hire_date, sys_user_id)
                values (?, 1, 1, '2026-01-01', ?) returning id
                """, Long.class, empName, userId);
    }

    /** 10 月全部工作日报已交 (18:00 首交), 除 skip 那天不交 */
    private void insertMonthReports(long empId, LocalDate skip) {
        Long userId = jdbc.queryForObject(
                "select sys_user_id from hros_employee where id = ?", Long.class, empId);
        for (LocalDate date = LocalDate.of(2026, 10, 1);
                !date.isAfter(LocalDate.of(2026, 10, 31)); date = date.plusDays(1)) {
            if (date.getDayOfWeek().getValue() > 5 || date.equals(skip)) {
                continue;
            }
            jdbc.update("""
                    insert into work_report (reporter_user_id, reporter_name, period_date, content,
                                             receivers, created_at)
                    values (?, 'rst_一', ?, '{"today":"x","plan":"","others":""}'::jsonb,
                            '[]'::jsonb, ?)
                    """, userId, date, date.atTime(18, 0));
        }
    }

    private static Map<String, Object> firstRow(String json) {
        List<Map<String, Object>> rows = JsonPath.parse(json).read("$.data.rows[*]");
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    private String getAs(String session, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}