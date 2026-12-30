package com.jc.oa;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 考勤日历与排班回归 (排班打卡联动测试 SH / FX / SC / MD 回归类):
 * 班次校验、固定班工作日 / 大小周 / 节假日 / 补班日 / 组特殊日期优先级、排班矩阵清班与周期铺排、
 * 按当天班次判定、一人一组与换组后按新模式重算。
 */
class AttendanceCalendarFlowTest extends AttendanceTestSupport {

    private String saveShift(Map<String, Object> fields) {
        Map<String, Object> body = new HashMap<>(fields);
        body.put("name", uniq("ATT-SH"));
        body.put("shiftType", 1);
        return post("/api/attendance/shift/save", body);
    }

    private long holiday(String date, int dayType) {
        String resp = post("/api/attendance/holiday/save", Map.of("holidayDate", date, "dayType", dayType, "name", "考勤集成测试"));
        assertOk(resp);
        return idIn(resp);
    }

    private void dropHoliday(long id) {
        assertOk(post("/api/attendance/holiday/delete", Map.of("id", String.valueOf(id))));
    }

    private String setShift(long empId, String from, String to, Long shiftId) {
        Map<String, Object> body = new HashMap<>(Map.of("employeeId", String.valueOf(empId), "startDate", from, "endDate", to));
        if (shiftId != null) {
            body.put("shiftId", String.valueOf(shiftId));
        }
        return post("/api/attendance/schedule/set", body);
    }

    @Test
    @DisplayName("SH 班次: 区间+午休 7.5h; 跨夜/午休越界拒 ATT-1004/1005; 缺午休拒 1005; 宽限 121 拒 ATT-1063; 挂接中拒删 ATT-1046")
    void shiftValidation() {
        String std = saveShift(Map.of("workStart", "09:00", "workEnd", "18:00", "restStart", "12:00", "restEnd", "13:30"));
        assertThat(dataValue(std, "workHours")).isEqualTo("7.5");
        assertThat(code(saveShift(Map.of("workStart", "22:00", "workEnd", "06:00")))).isEqualTo("ATT-1004");
        assertThat(code(saveShift(Map.of("workStart", "09:00", "workEnd", "18:00",
                "restStart", "17:00", "restEnd", "19:00")))).isEqualTo("ATT-1005");
        assertThat(code(saveShift(Map.of("workStart", "09:00", "workEnd", "18:00")))).isEqualTo("ATT-1005");
        assertThat(code(saveShift(Map.of("workStart", "09:00", "workEnd", "18:00", "restStart", "12:00",
                "restEnd", "13:30", "graceMinutes", 121)))).isEqualTo("ATT-1063");
        long shiftId = idIn(std);
        group(shiftId, 1, MON_TO_FRI);
        assertThat(code(post("/api/attendance/shift/delete", Map.of("id", String.valueOf(shiftId))))).isEqualTo("ATT-1046");
    }

    @Test
    @DisplayName("FX01 固定组周一至五: 工作日出日结行, 周末无行")
    void fixedGroupWeekdaysOnly() {
        long emp = employee(fixedGroup());
        assertOk(recalc(emp, "2026-07-06", "2026-07-12"));
        for (String d : List.of("2026-07-06", "2026-07-07", "2026-07-08", "2026-07-09", "2026-07-10")) {
            assertThat(daily(emp, d)).as(d).isNotNull();
        }
        assertThat(daily(emp, "2026-07-11")).isNull();
        assertThat(daily(emp, "2026-07-12")).isNull();
    }

    @Test
    @DisplayName("FX03 大小周: 相邻两周的周六恰一个出勤")
    void biweeklyAlternatesSaturday() {
        String resp = post("/api/attendance/group/save", Map.of("name", uniq("ATT-BW"), "shiftId", String.valueOf(stdShift()),
                "attendanceType", 1, "workdays", MON_TO_FRI, "workdays2", List.of(1, 2, 3, 4, 5, 6),
                "biweekly", true, "enabled", true));
        assertOk(resp);
        long emp = employee(idIn(resp));
        assertOk(recalc(emp, "2026-07-06", "2026-07-19"));
        assertThat(daily(emp, "2026-07-11") == null).isNotEqualTo(daily(emp, "2026-07-18") == null);
    }

    @Test
    @DisplayName("FX04/FX05 全局节假日: 休日落工作日无行; 补班日落周六出勤, 未打卡旷工")
    void holidayRestAndMakeupWork() {
        long rest = holiday("2026-06-15", 1);
        long work = holiday("2026-06-13", 2);
        try {
            long emp = employee(fixedGroup());
            assertOk(recalc(emp, "2026-06-13", "2026-06-16"));
            assertThat(daily(emp, "2026-06-15")).isNull();
            assertThat(statusOn(emp, "2026-06-16")).isEqualTo(5);
            assertThat(statusOn(emp, "2026-06-13")).isEqualTo(5);
        } finally {
            dropHoliday(rest);
            dropHoliday(work);
        }
    }

    @Test
    @DisplayName("FX06/FX07 组特殊日期: 「无需打卡」压过全局补班日, 「需打卡」压过周日")
    void groupSpecialDayWins() {
        long work = holiday("2026-06-20", 2);
        try {
            long groupId = fixedGroup();
            assertOk(post("/api/attendance/group/special/save",
                    Map.of("groupId", String.valueOf(groupId), "specialDate", "2026-06-20", "dayType", 1)));
            assertOk(post("/api/attendance/group/special/save",
                    Map.of("groupId", String.valueOf(groupId), "specialDate", "2026-06-21", "dayType", 2)));
            long emp = employee(groupId);
            assertOk(recalc(emp, "2026-06-20", "2026-06-21"));
            assertThat(daily(emp, "2026-06-20")).isNull();
            assertThat(daily(emp, "2026-06-21")).isNotNull();
        } finally {
            dropHoliday(work);
        }
    }

    @Test
    @DisplayName("SC03/SC04 排班矩阵: 清班 = 休无日结; 固定组员工设班拒 ATT-1077")
    void scheduleClearAndFixedReject() {
        long std = stdShift();
        long emp = employee(group(std, 2, MON_TO_FRI));
        assertOk(setShift(emp, "2026-07-06", "2026-07-08", std));
        assertOk(setShift(emp, "2026-07-07", "2026-07-07", null));
        assertOk(recalc(emp, "2026-07-06", "2026-07-08"));
        assertThat(daily(emp, "2026-07-06")).isNotNull();
        assertThat(daily(emp, "2026-07-07")).isNull();
        assertThat(daily(emp, "2026-07-08")).isNotNull();
        long fixed = employee(fixedGroup());
        assertThat(code(setShift(fixed, "2026-07-06", "2026-07-06", std))).isEqualTo("ATT-1077");
    }

    @Test
    @DisplayName("SC06 周循环计划: 5 天工作班 + 2 天休, 铺 2 周物化 10 个工作日")
    void planRunMaterializesWeekdays() {
        pin("2026-07-01 09:00:00");
        long std = stdShift();
        long groupId = group(std, 2, MON_TO_FRI);
        long emp = employee(groupId);
        String s = String.valueOf(std);
        String seq = String.format("[\"%s\",\"%s\",\"%s\",\"%s\",\"%s\",\"0\",\"0\"]", s, s, s, s, s);
        String plan = post("/api/attendance/schedule-plan/save", Map.of("groupId", String.valueOf(groupId), "name", uniq("ATT-PLAN"),
                "shiftSeq", seq, "startDate", "2026-07-06", "enabled", true));
        assertOk(plan);
        assertOk(post("/api/attendance/schedule-plan/run", Map.of("id", String.valueOf(idIn(plan)), "weeks", 2)));
        List<Map<String, Object>> cells = rows(get("/api/attendance/schedules?employeeId=" + emp + "&from=2026-07-06&to=2026-07-19"));
        assertThat(cells).hasSize(10);
    }

    @Test
    @DisplayName("SC06b 铺排周数越界显式拒 ATT-1104 (F11: 原 Math.min 静默截断), 下沿与上沿边界放行")
    void planRunWeeksOutOfRangeRejected() {
        pin("2026-07-01 09:00:00");
        long std = stdShift();
        long groupId = group(std, 2, MON_TO_FRI);
        long emp = employee(groupId);
        String s = String.valueOf(std);
        String seq = String.format("[\"%s\",\"%s\",\"%s\",\"%s\",\"%s\",\"0\",\"0\"]", s, s, s, s, s);
        String plan = post("/api/attendance/schedule-plan/save", Map.of("groupId", String.valueOf(groupId),
                "name", uniq("ATT-PLAN"), "shiftSeq", seq, "startDate", "2026-07-06", "enabled", true));
        assertOk(plan);
        String id = String.valueOf(idIn(plan));
        String cells = "/api/attendance/schedules?employeeId=" + emp + "&from=2026-07-06&to=2026-08-30";
        // weeks 缺省 = 2 周 (10 个工作日)
        assertOk(post("/api/attendance/schedule-plan/run", Map.of("id", id)));
        assertThat(rows(get(cells))).as("缺省 2 周").hasSize(10);
        // weeks=8 上沿放行 = 8 周 (40 个工作日)
        assertOk(post("/api/attendance/schedule-plan/run", Map.of("id", id, "weeks", 8)));
        assertThat(rows(get(cells))).as("上沿 8 周放行").hasSize(40);
        // weeks=9 / 0 显式拒, 且不落铺排
        assertThat(code(post("/api/attendance/schedule-plan/run", Map.of("id", id, "weeks", 9))))
                .as("超 8 周明说, 不再静默铺 8 周").isEqualTo("ATT-1104");
        assertThat(code(post("/api/attendance/schedule-plan/run", Map.of("id", id, "weeks", 0))))
                .as("下沿一并显式拒").isEqualTo("ATT-1104");
        assertThat(rows(get(cells))).as("被拒的铺排不落格").hasSize(40);
    }

    @Test
    @DisplayName("SC12 按当天班次判定: 早班日 08:10 迟到 70 分, 晚班日 14:00 正常")
    void dayShiftDrivesJudgement() {
        long early = shift(Map.of("workStart", "07:00", "workEnd", "15:00", "restStart", "12:00",
                "restEnd", "13:00", "graceMinutes", 0));
        long late = shift(Map.of("workStart", "14:00", "workEnd", "22:00", "restStart", "17:00",
                "restEnd", "18:00", "graceMinutes", 0));
        long emp = employee(group(stdShift(), 2, MON_TO_FRI));
        assertOk(setShift(emp, "2026-07-20", "2026-07-20", early));
        assertOk(setShift(emp, "2026-07-21", "2026-07-21", late));
        day(emp, "2026-07-20", "08:10", "15:00");
        day(emp, "2026-07-21", "14:00", "22:00");
        assertOk(recalc(emp, "2026-07-20", "2026-07-21"));
        Map<String, Object> d20 = daily(emp, "2026-07-20");
        assertThat(((Number) d20.get("status")).intValue()).isEqualTo(2);
        assertThat(((Number) d20.get("lateMinutes")).intValue()).isEqualTo(70);
        assertThat(statusOn(emp, "2026-07-21")).isEqualTo(1);
    }

    @Test
    @DisplayName("MD01/MD02 一人一组 (ATT-1011); 固定换排班后重算历史按新模式 (无排班 = 休)")
    void oneGroupAndSwitchRecalc() {
        long fixedGroup = fixedGroup();
        long schGroup = group(stdShift(), 2, MON_TO_FRI);
        long emp = employee(fixedGroup);
        assertThat(code(bind(schGroup, emp))).isEqualTo("ATT-1011");
        day(emp, "2026-07-06", "09:00", "18:00");
        assertOk(recalc(emp, "2026-07-06", "2026-07-06"));
        assertThat(statusOn(emp, "2026-07-06")).isEqualTo(1);
        assertOk(post("/api/attendance/member/unbind", Map.of("groupId", String.valueOf(fixedGroup),
                "employeeIds", List.of(String.valueOf(emp)), "confirmUnsettled", true)));
        assertOk(bind(schGroup, emp));
        assertOk(recalc(emp, "2026-07-06", "2026-07-06"));
        assertThat(daily(emp, "2026-07-06")).isNull();
    }

    @Test
    @DisplayName("F13/SC08 重铺周期计划: 手动改过的班与手动清成休息的格都不被冲回 (已批调换班由审批联动类钉)")
    void planRunKeepsManualCells() {
        pin("2026-07-01 09:00:00");
        long std = stdShift();
        long late = shift(Map.of("workStart", "14:00", "workEnd", "22:00", "restStart", "17:00",
                "restEnd", "18:00", "graceMinutes", 0));
        long groupId = group(std, 2, MON_TO_FRI);
        long emp = employee(groupId);
        String s = String.valueOf(std);
        String seq = String.format("[\"%s\",\"%s\",\"%s\",\"%s\",\"%s\",\"0\",\"0\"]", s, s, s, s, s);
        String plan = post("/api/attendance/schedule-plan/save", Map.of("groupId", String.valueOf(groupId),
                "name", uniq("ATT-PLAN"), "shiftSeq", seq, "startDate", "2026-07-06", "enabled", true));
        assertOk(plan);
        long planId = idIn(plan);
        assertOk(post("/api/attendance/schedule-plan/run", Map.of("id", String.valueOf(planId), "weeks", 2)));
        assertOk(setShift(emp, "2026-07-07", "2026-07-07", late));
        assertOk(setShift(emp, "2026-07-08", "2026-07-08", null));
        assertOk(post("/api/attendance/schedule-plan/run", Map.of("id", String.valueOf(planId), "weeks", 2)));
        List<Map<String, Object>> cells = rows(get("/api/attendance/schedules?employeeId=" + emp
                + "&from=2026-07-07&to=2026-07-08"));
        assertThat(cells).hasSize(1);
        assertThat(String.valueOf(cells.get(0).get("shiftId"))).isEqualTo(String.valueOf(late));
        assertThat(((Number) cells.get(0).get("source")).intValue()).isEqualTo(1);
        // 07-09 仍按计划 (未人工动过的格照常重铺)
        assertThat(rows(get("/api/attendance/schedules?employeeId=" + emp
                + "&from=2026-07-09&to=2026-07-09"))).hasSize(1);
    }
}
