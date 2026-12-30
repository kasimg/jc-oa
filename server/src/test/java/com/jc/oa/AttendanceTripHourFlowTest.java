package com.jc.oa;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 小时公差真 PG 闭环 (V301, 计划档 docs/任务计划-小时出差外出-2026-12-01.md §3.1 表驱动):
 * 外出 (10) 填时刻 → 部分公差窗, 窗口内记公差带薪 (trip_minutes=窗口∩班次工时), 窗外按卡判 + 锚平移
 * (覆盖班起迟到锚=公差止 / 覆盖班止早退锚=公差起), 缺任一卡=缺卡不旷工; 满窗/无时刻=整天公差守恒;
 * 请假优先互斥 (同日有请假 → 公差忽略)。标准班 09:00~18:00 午休 12:00~13:30 (450min) 宽限 0。
 * 切片 1 外出 (表单已有时刻); 出差 (11) 表单时刻字段见切片 2。
 */
class AttendanceTripHourFlowTest extends AttendanceTestSupport {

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

    /** 外出单 (单日, ext.startTime/endTime; 无时刻 = 整天公差) */
    private static Map<String, Object> outing(String date, String start, String end) {
        Map<String, Object> form = new HashMap<>();
        form.put("formType", 10);
        form.put("startDate", date);
        form.put("endDate", date);
        form.put("reason", "测试小时公差");
        if (start != null) {
            form.put("ext", "{\"startTime\":\"" + start + "\",\"endTime\":\"" + end + "\"}");
        }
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
    @DisplayName("TH01 晚公差 17:00~18:00 卡 09:00/17:00: 早退锚=公差起 → 正常; trip_min=60; 月报计出勤 1")
    void eveningTripShiftsEarlyAnchor() {
        Who a = applicant(fixedGroup());
        approved(a, outing(DAY, "17:00", "18:00"));
        day(a.emp(), DAY, "09:00", "17:00");
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(1);
        assertThat(intOf(row, "earlyMinutes")).isZero();
        assertThat(intOf(row, "tripMinutes")).isEqualTo(60);
        assertOk(recalcMonth(a.emp(), 2026, 8));
        assertThat(new BigDecimal(String.valueOf(monthly(a.emp(), 2026, 8).get("attendDays"))))
                .isEqualByComparingTo("1");
    }

    @Test
    @DisplayName("TH02 晚公差 17:00~18:00 卡 09:00/16:50: 早退 10 (锚=公差起 17:00)")
    void eveningTripEarlyBeforeAnchor() {
        Who a = applicant(fixedGroup());
        approved(a, outing(DAY, "17:00", "18:00"));
        day(a.emp(), DAY, "09:00", "16:50");
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(3);
        assertThat(intOf(row, "earlyMinutes")).isEqualTo(10);
    }

    @Test
    @DisplayName("TH03 早公差 09:00~10:00 卡 10:00/18:00: 迟到锚=公差止 → 正常")
    void morningTripShiftsLateAnchor() {
        Who a = applicant(fixedGroup());
        approved(a, outing(DAY, "09:00", "10:00"));
        day(a.emp(), DAY, "10:00", "18:00");
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(1);
        assertThat(intOf(row, "lateMinutes")).isZero();
    }

    @Test
    @DisplayName("TH04 早公差 09:00~10:00 卡 10:05/18:00: 迟到 5 (锚=公差止 10:00)")
    void morningTripLateAfterAnchor() {
        Who a = applicant(fixedGroup());
        approved(a, outing(DAY, "09:00", "10:00"));
        day(a.emp(), DAY, "10:05", "18:00");
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(2);
        assertThat(intOf(row, "lateMinutes")).isEqualTo(5);
    }

    @Test
    @DisplayName("TH05 班中公差 14:00~15:00 四卡 09:00进/14:00离/15:00返/18:00出: 正常, trip_min=60")
    void middayTripKeepsAnchors() {
        Who a = applicant(fixedGroup());
        approved(a, outing(DAY, "14:00", "15:00"));
        fourCards(a.emp(), "09:00", "14:00", "15:00", "18:00");
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(1);
        assertThat(intOf(row, "tripMinutes")).isEqualTo(60);
    }

    @Test
    @DisplayName("TH14 班中公差缺中途卡: 仅 09:00/18:00 (无离岗返岗) → 缺卡; 缺返岗 likewise")
    void middayTripMissingMidCards() {
        Who a = applicant(fixedGroup());
        approved(a, outing(DAY, "14:00", "15:00"));
        day(a.emp(), DAY, "09:00", "18:00");
        assertThat(intOf(dailyAfterRecalc(a.emp()), "status")).isEqualTo(4);
        Who b = applicant(fixedGroup());
        approved(b, outing(DAY, "14:00", "15:00"));
        punch(b.emp(), 1, DAY + " 09:00:00");
        punch(b.emp(), 2, DAY + " 14:00:00");
        punch(b.emp(), 2, DAY + " 18:00:00");
        assertThat(intOf(dailyAfterRecalc(b.emp()), "status")).isEqualTo(4);
    }

    @Test
    @DisplayName("TH15 班中公差晚返岗 15:10 (锚假止 15:00) → 迟到 10; 早离岗 13:50 (锚假起 14:00) → 早退 10")
    void middayTripLateReturnEarlyDepart() {
        Who a = applicant(fixedGroup());
        approved(a, outing(DAY, "14:00", "15:00"));
        fourCards(a.emp(), "09:00", "14:00", "15:10", "18:00");
        Map<String, Object> late = dailyAfterRecalc(a.emp());
        assertThat(intOf(late, "status")).isEqualTo(2);
        assertThat(intOf(late, "lateMinutes")).isEqualTo(10);
        Who b = applicant(fixedGroup());
        approved(b, outing(DAY, "14:00", "15:00"));
        fourCards(b.emp(), "09:00", "13:50", "15:00", "18:00");
        Map<String, Object> early = dailyAfterRecalc(b.emp());
        assertThat(intOf(early, "status")).isEqualTo(3);
        assertThat(intOf(early, "earlyMinutes")).isEqualTo(10);
    }

    /** 班中窗四卡: 进 / 离岗 (下班卡) / 返岗 (上班卡) / 出 */
    private void fourCards(long emp, String in, String depart, String back, String out) {
        punch(emp, 1, DAY + " " + in + ":00");
        punch(emp, 2, DAY + " " + depart + ":00");
        punch(emp, 1, DAY + " " + back + ":00");
        punch(emp, 2, DAY + " " + out + ":00");
    }

    @Test
    @DisplayName("TH06 班中公差仅上班卡: 缺卡不旷工")
    void tripMissingCardNotAbsent() {
        Who a = applicant(fixedGroup());
        approved(a, outing(DAY, "14:00", "15:00"));
        day(a.emp(), DAY, "09:00", null);
        assertThat(intOf(dailyAfterRecalc(a.emp()), "status")).isEqualTo(4);
    }

    @Test
    @DisplayName("TH07 公差恰午休 12:00~13:30 四卡 09:00/12:00离/13:30返/18:00: trip_min=0 (扣午休), 正常")
    void tripDuringLunchZeroMinutes() {
        Who a = applicant(fixedGroup());
        approved(a, outing(DAY, "12:00", "13:30"));
        fourCards(a.emp(), "09:00", "12:00", "13:30", "18:00");
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(1);
        assertThat(intOf(row, "tripMinutes")).isZero();
    }

    @Test
    @DisplayName("TH08 满窗 09:00~18:00: 整天公差 NORMAL, trip_min=450")
    void fullWindowFullDayTrip() {
        Who a = applicant(fixedGroup());
        approved(a, outing(DAY, "09:00", "18:00"));
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(1);
        assertThat(intOf(row, "tripMinutes")).isEqualTo(450);
    }

    @Test
    @DisplayName("TH09 无时刻旧单: 整天公差守恒 NORMAL, trip_min=450")
    void noTimeFullDayTripConserved() {
        Who a = applicant(fixedGroup());
        approved(a, outing(DAY, null, null));
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(1);
        assertThat(intOf(row, "tripMinutes")).isEqualTo(450);
    }

    @Test
    @DisplayName("TH11 出差 (11) 17:00~18:00 卡 09:00/17:00: 同外出晚窗 → 正常 trip_min=60 (切片2 表单时刻)")
    void businessTripHourWindow() {
        Who a = applicant(fixedGroup());
        Map<String, Object> form = new HashMap<>();
        form.put("formType", 11);
        form.put("startDate", DAY);
        form.put("endDate", DAY);
        form.put("reason", "测试出差小时窗");
        form.put("ext", "{\"startTime\":\"17:00\",\"endTime\":\"18:00\"}");
        approved(a, form);
        day(a.emp(), DAY, "09:00", "17:00");
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(1);
        assertThat(intOf(row, "earlyMinutes")).isZero();
        assertThat(intOf(row, "tripMinutes")).isEqualTo(60);
    }

    @Test
    @DisplayName("TH10 请假优先互斥: 同日整天事假 + 外出窗 → 公差忽略, 走请假档 trip_min=0")
    void leavePriorityOverTrip() {
        Who a = applicant(fixedGroup());
        approved(a, Map.of("formType", 9, "leaveType", 1, "startDate", DAY, "endDate", DAY,
                "reason", "测试互斥", "ext", "{\"hours\":2}"));
        approved(a, outing(DAY, "17:00", "18:00"));
        Map<String, Object> row = dailyAfterRecalc(a.emp());
        assertThat(intOf(row, "status")).isEqualTo(6);
        assertThat(intOf(row, "tripMinutes")).isZero();
        assertThat(intOf(row, "leaveMinutes")).isEqualTo(120);
    }

    @Test
    @DisplayName("TH12 午休后出差 13:30~18:00: 中午 12:00 离岗卡不算早退 (扣午休间隙); 11:30 走早退 30")
    void tripAfterLunchExcludesLunchFromEarly() {
        Who a = applicant(fixedGroup());
        approved(a, outing(DAY, "13:30", "18:00"));
        day(a.emp(), DAY, "09:00", "12:00");
        Map<String, Object> noon = dailyAfterRecalc(a.emp());
        assertThat(intOf(noon, "status")).isEqualTo(1);
        assertThat(intOf(noon, "earlyMinutes")).isZero();
        Who b = applicant(fixedGroup());
        approved(b, outing(DAY, "13:30", "18:00"));
        day(b.emp(), DAY, "09:00", "11:30");
        Map<String, Object> early = dailyAfterRecalc(b.emp());
        assertThat(intOf(early, "status")).isEqualTo(3);
        assertThat(intOf(early, "earlyMinutes")).isEqualTo(30);
    }

    @Test
    @DisplayName("TH13 上午出差 09:00~12:00 (止于午休前): 下午 13:30 返岗卡不算迟到 (扣午休); 13:35 迟到 5")
    void morningTripExcludesLunchFromLate() {
        Who a = applicant(fixedGroup());
        approved(a, outing(DAY, "09:00", "12:00"));
        day(a.emp(), DAY, "13:30", "18:00");
        Map<String, Object> normal = dailyAfterRecalc(a.emp());
        assertThat(intOf(normal, "status")).isEqualTo(1);
        assertThat(intOf(normal, "lateMinutes")).isZero();
        Who b = applicant(fixedGroup());
        approved(b, outing(DAY, "09:00", "12:00"));
        day(b.emp(), DAY, "13:35", "18:00");
        Map<String, Object> late = dailyAfterRecalc(b.emp());
        assertThat(intOf(late, "status")).isEqualTo(2);
        assertThat(intOf(late, "lateMinutes")).isEqualTo(5);
    }
}