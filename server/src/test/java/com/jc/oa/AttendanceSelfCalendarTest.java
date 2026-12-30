package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GET /api/attendance/self/calendar HTTP 级测试 (任务计划刀: 自助月打卡日历)。
 * 钉: 壳形状 / 月汇总与 /self/monthly 同源同值 / 逐日应上班次锚 (固定制位图+节假日,
 * 排班制矩阵含休息班) / 日状态与卡流水装配 / 作废卡不出 / month 闸 (空=本月, 非法 ATT-1116,
 * 无月行 ATT-1037 同回)。月份一律显式传参钉确定性; 「本月」格用 OaTime 业务时区现算。
 * 夹具走主树 AttendanceTestSupport (班次/组/月报/日结/卡桩为本类私有 SQL 小件: 固定名会撞唯一索引,
 * 一律 uniq 取名; 2026-10-01 国庆节在 V144 种子里, 不另插)。
 */
class AttendanceSelfCalendarTest extends AttendanceTestSupport {

    private static final ObjectMapper OM = new ObjectMapper();

    @Test
    @SuppressWarnings("unchecked")
    void fixedGroupMonthCalendarMatchesMonthlySourceAndAssemblesDays() throws Exception {
        String shiftName = uniq("月历白班");
        long shiftId = calendarShift(shiftName, 1);
        long groupId = calendarGroup(uniq("月历固定组"), shiftId, 1);
        long empId = employee(groupId);
        String session = account(empId);
        calendarMonthly(empId, 2026, 10);
        calendarDaily(empId, groupId, "2026-10-19", 1);
        calendarDaily(empId, groupId, "2026-10-20", 2);
        calendarPunch(empId, groupId, "2026-10-19", 1, "2026-10-19 09:00:00+08", false);
        calendarPunch(empId, groupId, "2026-10-19", 2, "2026-10-19 18:00:00+08", false);
        calendarPunch(empId, groupId, "2026-10-19", 1, "2026-10-19 08:00:00+08", true);

        String body = getAs(session, "/api/attendance/self/calendar?month=2026-10");
        assertThat(JsonPath.<String>read(body, "$.code")).isEqualTo("OK");
        assertThat(JsonPath.<Map<String, Object>>read(body, "$.data.hiddenColumns")).isNotNull();

        assertMonthlySameAsSelfMonthly(session, body);
        List<Map<String, Object>> days = JsonPath.read(body, "$.data.rows.days");
        assertThat(days).hasSize(31);
        List<String> dates = days.stream().map(d -> (String) d.get("workDate")).toList();
        assertThat(dates).isSorted().startsWith("2026-10-01").endsWith("2026-10-31");
        assertRestDays(days);
        assertWorkDayWithPunches(days, shiftName);
        assertLateDayWithoutPunches(days);
        assertDailyRowsSameAsSelfMonthly(session);
    }

    /** 月汇总与 /self/monthly 同源同值 (聚合复用 monthlyDetail —— 壳不同, rows.monthly 恒等) */
    private void assertMonthlySameAsSelfMonthly(String session, String body) throws Exception {
        JsonNode calendarMonthly = OM.readTree(body).at("/data/rows/monthly");
        JsonNode monthlyMonthly = OM.readTree(
                getAs(session, "/api/attendance/self/monthly?year=2026&month=10")).at("/data/rows/monthly");
        assertThat(calendarMonthly).isEqualTo(monthlyMonthly);
        assertThat(calendarMonthly.get("statYear").asInt()).isEqualTo(2026);
        assertThat(calendarMonthly.get("statMonth").asInt()).isEqualTo(10);
    }

    /** 节假日 10-01 (周四) 与周六 10-03: 不应出勤, 班次词面空串, 无日结行 status 出 null */
    private void assertRestDays(List<Map<String, Object>> days) {
        Map<String, Object> holiday = dayOf(days, "2026-10-01");
        assertThat(holiday).containsEntry("workday", false)
                .containsEntry("shiftName", "").containsEntry("shiftSpan", "")
                .containsEntry("status", null).containsEntry("statusText", "");
        assertThat(dayOf(days, "2026-10-03")).containsEntry("workday", false);
    }

    /** 工作日 10-19 (周一): 班次锚 + 正常态 + 实打卡 (作废卡不出, 时刻升序) */
    @SuppressWarnings("unchecked")
    private void assertWorkDayWithPunches(List<Map<String, Object>> days, String shiftName) {
        Map<String, Object> work = dayOf(days, "2026-10-19");
        assertThat(work).containsEntry("workday", true)
                .containsEntry("shiftName", shiftName).containsEntry("shiftSpan", "09:00~18:00")
                .containsEntry("status", 1).containsEntry("statusText", "正常");
        List<Map<String, Object>> punches = (List<Map<String, Object>>) work.get("punches");
        assertThat(punches).hasSize(2);
        assertThat(punches.get(0)).containsEntry("punchedAt", "2026-10-19 09:00:00")
                .containsEntry("punchType", 1).containsEntry("stageNo", 1);
        assertThat(punches.get(1)).containsEntry("punchedAt", "2026-10-19 18:00:00")
                .containsEntry("punchType", 2).containsEntry("stageNo", 1);
    }

    /** 迟到态 10-20 无卡: 状态照出, punches 空数组 */
    private void assertLateDayWithoutPunches(List<Map<String, Object>> days) {
        Map<String, Object> late = dayOf(days, "2026-10-20");
        assertThat(late).containsEntry("status", 2).containsEntry("statusText", "迟到");
        assertThat((List<?>) late.get("punches")).isEmpty();
    }

    /** 日结状态与 /self/monthly 的当月日结行逐日一致 (同源对账) */
    private void assertDailyRowsSameAsSelfMonthly(String session) {
        List<Map<String, Object>> monthlyDays = JsonPath.read(
                getAs(session, "/api/attendance/self/monthly?year=2026&month=10"), "$.data.rows.days");
        assertThat(monthlyDays).hasSize(2);
        assertThat(monthlyDays.stream().filter(d -> "2026-10-19".equals(d.get("workDate")))
                .findFirst().orElseThrow()).containsEntry("status", 1);
    }

    @Test
    void scheduledGroupUsesScheduleMatrixWithRestShift() {
        String workName = uniq("月历早班");
        String restName = uniq("月历休息班");
        long workShift = calendarShift(workName, 1);
        long restShift = calendarShift(restName, 2);
        long groupId = calendarGroup(uniq("月历排班组"), workShift, 2);
        long empId = employee(groupId);
        String session = account(empId);
        calendarMonthly(empId, 2026, 11);
        calendarSchedule(empId, groupId, workShift, "2026-11-02");
        calendarSchedule(empId, groupId, restShift, "2026-11-03");

        String body = getAs(session, "/api/attendance/self/calendar?month=2026-11");
        List<Map<String, Object>> days = JsonPath.read(body, "$.data.rows.days");
        assertThat(days).hasSize(30);
        // 排班日=工作班: 应上; 排班日=休息班: 当日休 (词面照出, workday=false); 无排班日: 休
        assertThat(dayOf(days, "2026-11-02")).containsEntry("workday", true)
                .containsEntry("shiftName", workName).containsEntry("shiftSpan", "09:00~18:00");
        assertThat(dayOf(days, "2026-11-03")).containsEntry("workday", false)
                .containsEntry("shiftName", restName);
        assertThat(dayOf(days, "2026-11-04")).containsEntry("workday", false)
                .containsEntry("shiftName", "");
    }

    @Test
    void unboundGroupEmployeeSeesAllRestAndMonthDefaultsToCurrent() {
        YearMonth current = YearMonth.now(OaTime.ZONE);
        long empId = employee(null);
        String session = account(empId);
        calendarMonthly(empId, current.getYear(), current.getMonthValue());

        String body = getAs(session, "/api/attendance/self/calendar");
        assertThat(JsonPath.<Integer>read(body, "$.data.rows.monthly.statMonth"))
                .isEqualTo(current.getMonthValue());
        List<Map<String, Object>> days = JsonPath.read(body, "$.data.rows.days");
        assertThat(days).hasSize(current.lengthOfMonth());
        assertThat(days.stream().filter(d -> Boolean.TRUE.equals(d.get("workday")))).isEmpty();
        assertThat(days.get(0)).containsEntry("shiftName", "").containsEntry("shiftSpan", "");
    }

    @Test
    void invalidMonthFormatRejectedWithChineseMessage() {
        long empId = employee(null);
        String session = account(empId);
        for (String bad : new String[] {"2026-13", "2026-1", "202610", "abc", "2026-00"}) {
            String body = getAs(session, "/api/attendance/self/calendar?month=" + bad);
            assertThat(JsonPath.<String>read(body, "$.code")).as("month=" + bad).isEqualTo("ATT-1116");
            assertThat(JsonPath.<String>read(body, "$.message"))
                    .as("month=" + bad).contains("不是合法的 YYYY-MM 格式");
        }
    }

    @Test
    void missingMonthlyRowFallsBackToSameGateAsSelfMonthly() {
        long shiftId = calendarShift(uniq("月历白班"), 1);
        long groupId = calendarGroup(uniq("月历固定组"), shiftId, 1);
        long empId = employee(groupId);
        String session = account(empId);
        String body = getAs(session, "/api/attendance/self/calendar?month=2026-12");
        assertThat(JsonPath.<String>read(body, "$.code")).isEqualTo("ATT-1037");
    }

    // ---------- 小件 ----------

    private Map<String, Object> dayOf(List<Map<String, Object>> days, String workDate) {
        return days.stream().filter(d -> workDate.equals(d.get("workDate"))).findFirst().orElseThrow();
    }

    /** 班次桩 (1 工作班 09:00~18:00 / 2 休息班 00:00~00:01); 返回班次 id。
     *  V220 起列名 work_start/work_end (原 start_1/end_1 已改名)。 */
    private long calendarShift(String name, int shiftType) {
        jdbc.update("""
                insert into hros_att_shift (name, shift_type, work_start, work_end, rest_start, rest_end,
                    work_hours, created_at, updated_at, deleted)
                values (?, ?, TIME '09:00', TIME '18:00', TIME '12:00', TIME '13:00', 8.0,
                    now(), now(), false)
                """, name, shiftType);
        return jdbc.queryForObject("select id from hros_att_shift where name = ? and deleted = false",
                Long.class, name);
    }

    /** 考勤组桩 (attendanceType 1 固定制 / 2 排班制; 周一至周五位图 31); 返回组 id */
    private long calendarGroup(String name, long shiftId, int attendanceType) {
        jdbc.update("""
                insert into hros_att_group (name, workdays, enabled, attendance_type, shift_id,
                    scope_department_ids, scope_employee_ids, created_at, updated_at, deleted)
                values (?, 31, true, ?, ?, '[]'::jsonb, '[]'::jsonb, now(), now(), false)
                """, name, attendanceType, shiftId);
        return jdbc.queryForObject("select id from hros_att_group where name = ? and deleted = false",
                Long.class, name);
    }

    /** 打卡卡桩 (source=2 门户自助, stage_no=1; voided=true 造作废卡验逻辑删过滤) */
    private void calendarPunch(long empId, Long groupId, String workDate, int punchType,
            String punchedAt, boolean voided) {
        jdbc.update("""
                insert into hros_att_punch (employee_id, group_id, work_date, punch_type, punched_at,
                    source, stage_no, deleted, created_at, updated_at)
                values (?, ?, ?::date, ?, ?::timestamptz, 2, 1, ?, now(), now())
                """, empId, groupId, workDate, punchType, punchedAt, voided);
    }

    /** 日结行桩 (status 照 AttendanceDailyStatusEnum; leave_portion 恒 1) */
    private void calendarDaily(long empId, long groupId, String workDate, int status) {
        jdbc.update("""
                insert into hros_att_daily (employee_id, group_id, work_date, should_attend, status,
                    late_minutes, early_minutes, leave_portion, deleted, created_at, updated_at)
                values (?, ?, ?::date, true, ?, 0, 0, 1, false, now(), now())
                """, empId, groupId, workDate, status);
    }

    /** 月汇总行桩 (计数档全 0, leave_days 0; confirm_status 恒 0 未确认) */
    private void calendarMonthly(long empId, int year, int month) {
        jdbc.update("""
                insert into hros_att_monthly (employee_id, stat_year, stat_month, should_days,
                    attend_days, late_count, late_minutes, early_count, early_minutes, miss_card_count,
                    absent_days, leave_days, overtime_count, confirm_status, deleted,
                    created_at, updated_at)
                values (?, ?, ?, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false, now(), now())
                """, empId, year, month);
    }

    /** 排班行桩 (排班制组日锚) */
    private void calendarSchedule(long empId, long groupId, long shiftId, String workDate) {
        jdbc.update("""
                insert into hros_att_schedule (employee_id, work_date, shift_id, group_id, source,
                    deleted, created_at, updated_at)
                values (?, ?::date, ?, ?, 1, false, now(), now())
                """, empId, workDate, shiftId, groupId);
    }
}
