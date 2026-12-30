package com.jc.oa;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 小时假免卡时段真 PG 闭环 (V300, 计划档 docs/任务计划-小时假免卡时段-2026-11-30.md §3.1 表驱动):
 * 事假小时制单 (ext.hours + startTime/endTime, 半日档空) 只免假窗口, 窗外按卡判 + 锚平移
 * (覆盖班起迟到锚=假止 / 覆盖班止早退锚=假起), 缺任一卡=缺卡不旷工, 窗口⊇整班退化整天假,
 * 无时刻旧单回落整天免卡 (LV03 守恒)。月报 V332: 实出勤 1 − 折天 (0.867) + leave_days 折天三位小数。
 * 标准班 09:00~18:00 午休 12:00~13:30 (450min) 宽限 0; 1h 折天 = 60/450 = 0.133。
 */
class AttendanceHourLeaveFlowTest extends AttendanceTestSupport {

    private static final String DAY = "2026-08-05";

    private record Who(long emp, String session) {
    }

    private long approverUserId;
    private String approverSession;
    private long deptId;

    @BeforeEach
    void approverAndDept() {
        long approverEmp = employee(null);
        approverSession = account(approverEmp);
        approverUserId = userIdOf(approverEmp);
        deptId = deptLedBy(approverEmp);
    }

    private Who applicant(long groupId) {
        long emp = employee(groupId);
        moveTo(emp, deptId);
        return new Who(emp, account(emp));
    }

    /** 小时假单 (单日, ext.hours + 起止时刻; 半日档空 → 窗口推导) */
    private static Map<String, Object> hourLeave(String date, String hours, String start, String end) {
        Map<String, Object> form = new HashMap<>();
        form.put("formType", 9);
        form.put("leaveType", 1);
        form.put("startDate", date);
        form.put("endDate", date);
        form.put("ext", "{\"hours\":" + hours + ",\"startTime\":\"" + start + "\",\"endTime\":\"" + end + "\"}");
        return form;
    }

    private void approved(Who who, Map<String, Object> form) {
        long id = apply(who.session(), form, approverUserId);
        assertOk(approve(approverSession, id));
    }

    private Map<String, Object> dailyAfterRecalc(long emp) {
        assertOk(recalc(emp, DAY, DAY));
        Map<String, Object> row = daily(emp, DAY);
        assertThat(row).as("重算后应有日结行").isNotNull();
        return row;
    }

    private static int intOf(Map<String, Object> row, String key) {
        return row.get(key) == null ? 0 : ((Number) row.get(key)).intValue();
    }

    @Test
    @DisplayName("HL01 晚假 17:00~18:00 卡 09:00/17:00: 早退锚=假起 → 正常; 月报实出勤 0.867 + 折天 0.133 = 1")
    void eveningLeaveShiftsEarlyAnchor() {
        Who a = applicant(fixedGroup());
        approved(a, hourLeave(DAY, "1", "17:00", "18:00"));
        day(a.emp(), DAY, "09:00", "17:00");
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(1);
        assertThat(intOf(row, "earlyMinutes")).isZero();
        assertThat(intOf(row, "leavePortion")).isEqualTo(3);
        assertOk(recalcMonth(a.emp(), 2026, 8));
        Map<String, Object> month = monthly(a.emp(), 2026, 8);
        BigDecimal attend = new BigDecimal(String.valueOf(month.get("attendDays")));
        assertThat(attend).isEqualByComparingTo("0.867");
        assertThat(intOf(month, "leaveMinutes")).isEqualTo(60);
        assertThat(new BigDecimal(String.valueOf(month.get("leaveDays")))).isEqualByComparingTo("0.133");
        assertThat(new BigDecimal(String.valueOf(month.get("personalLeaveDays")))).isEqualByComparingTo("0.133");
        assertThat(attend.add(new BigDecimal(String.valueOf(month.get("leaveDays")))))
                .isEqualByComparingTo("1");
    }

    @Test
    @DisplayName("HL02 晚假 17:00~18:00 卡 09:00/16:50: 早退 10 分钟 (锚=假起 17:00)")
    void eveningLeaveEarlyBeforeAnchor() {
        Who a = applicant(fixedGroup());
        approved(a, hourLeave(DAY, "1", "17:00", "18:00"));
        day(a.emp(), DAY, "09:00", "16:50");
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(3);
        assertThat(intOf(row, "earlyMinutes")).isEqualTo(10);
    }

    @Test
    @DisplayName("HL03/HL10 晚假窗内下班卡 17:10 不判早退 (差值负折 0)")
    void eveningLeaveOffInsideWindow() {
        Who a = applicant(fixedGroup());
        approved(a, hourLeave(DAY, "1", "17:00", "18:00"));
        day(a.emp(), DAY, "09:00", "17:10");
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(1);
        assertThat(intOf(row, "earlyMinutes")).isZero();
    }

    @Test
    @DisplayName("HL04 早假 09:00~10:00 卡 10:00/18:00: 迟到锚=假止 → 正常")
    void morningLeaveShiftsLateAnchor() {
        Who a = applicant(fixedGroup());
        approved(a, hourLeave(DAY, "1", "09:00", "10:00"));
        day(a.emp(), DAY, "10:00", "18:00");
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(1);
        assertThat(intOf(row, "lateMinutes")).isZero();
    }

    @Test
    @DisplayName("HL05 早假 09:00~10:00 卡 10:05/18:00: 迟到 5 分钟 (锚=假止 10:00)")
    void morningLeaveLateAfterAnchor() {
        Who a = applicant(fixedGroup());
        approved(a, hourLeave(DAY, "1", "09:00", "10:00"));
        day(a.emp(), DAY, "10:05", "18:00");
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(2);
        assertThat(intOf(row, "lateMinutes")).isEqualTo(5);
    }

    @Test
    @DisplayName("HL06 班中假 14:00~15:00 四卡 09:00进/14:00离/15:00返/18:00出: 正常 (V281 返岗卡)")
    void middayLeaveKeepsAnchors() {
        Who a = applicant(fixedGroup());
        approved(a, hourLeave(DAY, "1", "14:00", "15:00"));
        punch(a.emp(), 1, DAY + " 09:00:00");
        punch(a.emp(), 2, DAY + " 14:00:00");
        punch(a.emp(), 1, DAY + " 15:00:00");
        punch(a.emp(), 2, DAY + " 18:00:00");
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(1);
        assertThat(intOf(row, "lateMinutes")).isZero();
        assertThat(intOf(row, "earlyMinutes")).isZero();
    }

    @Test
    @DisplayName("HL11 班中假缺返岗卡 (09:00进/14:00离/18:00出) → 缺卡; 晚返岗 15:10 → 迟到 10")
    void middayLeaveReturnCard() {
        Who a = applicant(fixedGroup());
        approved(a, hourLeave(DAY, "1", "14:00", "15:00"));
        punch(a.emp(), 1, DAY + " 09:00:00");
        punch(a.emp(), 2, DAY + " 14:00:00");
        punch(a.emp(), 2, DAY + " 18:00:00");
        assertThat(intOf(dailyAfterRecalc(a.emp()), "status")).isEqualTo(4);
        Who b = applicant(fixedGroup());
        approved(b, hourLeave(DAY, "1", "14:00", "15:00"));
        punch(b.emp(), 1, DAY + " 09:00:00");
        punch(b.emp(), 2, DAY + " 14:00:00");
        punch(b.emp(), 1, DAY + " 15:10:00");
        punch(b.emp(), 2, DAY + " 18:00:00");
        Map<String, Object> late = dailyAfterRecalc(b.emp());
        assertThat(intOf(late, "status")).isEqualTo(2);
        assertThat(intOf(late, "lateMinutes")).isEqualTo(10);
    }

    @Test
    @DisplayName("HL07 班中假仅上班卡 / HL08 早假无卡: 缺卡不旷工 (有假批着)")
    void hourLeaveMissingCardNotAbsent() {
        Who a = applicant(fixedGroup());
        approved(a, hourLeave(DAY, "1", "14:00", "15:00"));
        day(a.emp(), DAY, "09:00", null);
        assertThat(intOf(dailyAfterRecalc(a.emp()), "status")).isEqualTo(4);
        Who b = applicant(fixedGroup());
        approved(b, hourLeave(DAY, "1", "09:00", "10:00"));
        assertThat(intOf(dailyAfterRecalc(b.emp()), "status")).isEqualTo(4);
    }

    @Test
    @DisplayName("HL09 窗口⊇整班 (09:00~18:00, hours=7.5 合窗口工时 450min): 退化整天假 LEAVE 全零, portion=1")
    void fullWindowDegradesToFullLeave() {
        Who a = applicant(fixedGroup());
        approved(a, hourLeave(DAY, "7.5", "09:00", "18:00"));
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(6);
        assertThat(intOf(row, "lateMinutes")).isZero();
        assertThat(intOf(row, "earlyMinutes")).isZero();
        assertThat(intOf(row, "leavePortion")).isEqualTo(1);
    }

    @Test
    @DisplayName("HL10 无时刻旧单 (ext 仅 hours, LV03 夹具形): 回落整天免卡守恒")
    void hoursWithoutTimesFallsBackToFullLeave() {
        Who a = applicant(fixedGroup());
        approved(a, Map.of("formType", 9, "leaveType", 1, "startDate", DAY, "endDate", DAY,
                "ext", "{\"hours\":2}"));
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(6);
        assertThat(intOf(row, "leavePortion")).isEqualTo(1);
    }
}