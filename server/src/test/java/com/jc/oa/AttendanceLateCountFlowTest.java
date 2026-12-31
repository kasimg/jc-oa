package com.jc.oa;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 工资考勤全链刀② 验收 · 迟到计次与月报口径 (G1/G2/G7): 11-01 验收用例 DJ03、LS01–LS09、MR02–MR04 转绿。
 * 公司标准班 (09:00–18:00 午休 12:00–13:30, 宽限 0), 2026-07-06 为周一。
 * 期望值单源 docs/归档/任务计划-排班打卡联动测试-2026-11-01.md §1-B (B2–B4) + 总计划 §3 E1/G7。
 */
class AttendanceLateCountFlowTest extends AttendanceTestSupport {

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

    /** 逐日迟到分钟 (0 = 准时; "-" = 缺上班卡只打下班卡; "L" = 请假日不打卡) 补录 + 重算 + 月报 */
    private long lateDays(String[] dates, String[] lates) {
        long emp = employee(fixedGroup());
        for (int i = 0; i < dates.length; i++) {
            String in = lates[i].equals("-") ? null : lates[i].equals("L") ? null : String.format("09:%02d", Integer.parseInt(lates[i]));
            String out = lates[i].equals("L") ? null : "18:00";
            if (in != null || out != null) {
                day(emp, dates[i], in, out);
            }
        }
        return emp;
    }

    private int lateCount(long emp, String from, String to, int month) {
        assertOk(recalc(emp, from, to));
        assertOk(recalcMonth(emp, 2026, month));
        return num(monthly(emp, 2026, month), "lateCount");
    }

    @Test
    @DisplayName("DJ03 09:04:59 单日迟到 4 分钟: 日结记分钟不记次, 月报迟到 0 次 (B3)")
    void fourMinutesLateNotCounted() {
        long emp = employee(fixedGroup());
        day(emp, "2026-07-06", "09:04:59", "18:00");
        assertOk(recalc(emp, "2026-07-06", "2026-07-06"));
        assertThat(num(daily(emp, "2026-07-06"), "lateMinutes")).isEqualTo(4);
        assertOk(recalcMonth(emp, 2026, 7));
        assertThat(num(monthly(emp, 2026, 7), "lateCount")).isEqualTo(0);
        assertThat(num(monthly(emp, 2026, 7), "lateMinutes")).isEqualTo(4);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "LS01 周一至周三各 3 分 → 1 次 | 2026-07-06,2026-07-07,2026-07-08 | 3,3,3 | 1",
        "LS02 周一二 3 分·周三准时·周四五 3 分 → 0 次 | 2026-07-06,2026-07-07,2026-07-08,2026-07-09,2026-07-10 | 3,3,0,3,3 | 0",
        "LS03 周四五 2 分·周末·下周一 4 分 → 1 次 (休息日不断) | 2026-07-09,2026-07-10,2026-07-13 | 2,2,4 | 1",
        "LS04 3·7·3·3 → 1 次 (≥5 分当日记 1 并算断) | 2026-07-06,2026-07-07,2026-07-08,2026-07-09 | 3,7,3,3 | 1",
        "LS05 连续 6 个工作日 1–4 分 → 2 次 | 2026-07-06,2026-07-07,2026-07-08,2026-07-09,2026-07-10,2026-07-13 | 3,3,3,3,3,3 | 2",
        "LS08 周一 3·周二缺上班卡·周三四 3 → 0 次 (缺上班卡算断) | 2026-07-06,2026-07-07,2026-07-08,2026-07-09 | 3,-,3,3 | 0"})
    void lateStreakCounting(String name, String dates, String lates, int expected) {
        long emp = lateDays(dates.split(","), lates.split(","));
        assertThat(lateCount(emp, "2026-07-06", "2026-07-17", 7)).as(name).isEqualTo(expected);
    }

    @Test
    @DisplayName("LS06 7/30、7/31、8/3 各 3 分: 跨月清零 → 7 月 0 次, 8 月 0 次 (B4 每月 1 日清零)")
    void streakResetsAcrossMonth() {
        long emp = lateDays(new String[] {"2026-07-30", "2026-07-31", "2026-08-03"}, new String[] {"3", "3", "3"});
        assertThat(lateCount(emp, "2026-07-30", "2026-08-03", 7)).isEqualTo(0);
        assertOk(recalcMonth(emp, 2026, 8));
        assertThat(num(monthly(emp, 2026, 8), "lateCount")).isEqualTo(0);
    }

    @Test
    @DisplayName("保密区迟到累计: 周一 3·周二准时·周三 3·周四准时·周五 3 → 1 次 (非连续累计; 普通区同输入 0 次)")
    void confidentialLateAccumulatesNonConsecutively() {
        Long confDeptId = jdbc.queryForObject("select id from hros_department where name = '镇江保密区' "
                + "and deleted = false order by id limit 1", Long.class);
        long confEmp = employee(fixedGroup());
        moveTo(confEmp, confDeptId);
        for (String d : List.of("2026-07-06", "2026-07-08", "2026-07-10")) {
            day(confEmp, d, "09:03", "18:00");
        }
        for (String d : List.of("2026-07-07", "2026-07-09")) {
            day(confEmp, d, "09:00", "18:00");
        }
        assertThat(lateCount(confEmp, "2026-07-06", "2026-07-10", 7)).isEqualTo(1);

        long normalEmp = lateDays(new String[] {"2026-07-06", "2026-07-07", "2026-07-08",
                "2026-07-09", "2026-07-10"}, new String[] {"3", "0", "3", "0", "3"});
        assertThat(lateCount(normalEmp, "2026-07-06", "2026-07-10", 7)).isEqualTo(0);
    }

    @Test
    @DisplayName("LS07 周一 3 分·周二请假·周三四 3 分 → 0 次 (请假算断)")
    void leaveBreaksStreak() {
        long emp = employee(fixedGroup());
        moveTo(emp, deptId);
        String session = account(emp);
        long form = apply(session, Map.of("formType", 9, "leaveType", 1, "startDate", "2026-07-07",
                "endDate", "2026-07-07", "ext", "{\"hours\":2}"), approverUserId);
        assertOk(approve(approverSession, form));
        for (String d : List.of("2026-07-06", "2026-07-08", "2026-07-09")) {
            day(emp, d, "09:03", "18:00");
        }
        assertThat(lateCount(emp, "2026-07-06", "2026-07-09", 7)).isEqualTo(0);
        assertThat(statusOn(emp, "2026-07-07")).isEqualTo(6);
    }

    @Test
    @DisplayName("LS09 周一 3·周二 3 且缺下班卡·周三 3 → 迟到 1 次 + 缺卡 1 次 (缺下班卡不断; G2 同日多异常都记)")
    void missingOffCardKeepsStreak() {
        long emp = employee(fixedGroup());
        day(emp, "2026-07-06", "09:03", "18:00");
        day(emp, "2026-07-07", "09:03", null);
        day(emp, "2026-07-08", "09:03", "18:00");
        assertThat(lateCount(emp, "2026-07-06", "2026-07-08", 7)).isEqualTo(1);
        assertThat(num(monthly(emp, 2026, 7), "missCardCount")).isEqualTo(1);
    }

    @Test
    @DisplayName("DJ07/DJ11 同日迟到 10 分 + 早退 10 分 → 迟到 1 早退 1; 迟到 10 分 + 缺下班卡 → 迟到 1 缺卡 1 (G2)")
    void sameDayMultipleAnomalies() {
        long emp = employee(fixedGroup());
        day(emp, "2026-07-06", "09:10", "17:50");
        day(emp, "2026-07-07", "09:10", null);
        assertOk(recalc(emp, "2026-07-06", "2026-07-07"));
        assertOk(recalcMonth(emp, 2026, 7));
        Map<String, Object> m = monthly(emp, 2026, 7);
        assertThat(num(m, "lateCount")).isEqualTo(2);
        assertThat(num(m, "earlyCount")).isEqualTo(1);
        assertThat(num(m, "missCardCount")).isEqualTo(1);
    }

    @Test
    @DisplayName("MR02 月中入职 (8/12) 员工: 日结按在职截断, 8 月应出勤 14 天 (B11/G7)")
    void shouldDaysTruncatedByHireDate() {
        long emp = employeeHired(fixedGroup(), LocalDate.of(2026, 8, 12));
        assertOk(recalc(emp, "2026-08-01", "2026-08-31"));
        assertOk(recalcMonth(emp, 2026, 8));
        assertThat(num(monthly(emp, 2026, 8), "shouldDays")).isEqualTo(14);
        assertThat(daily(emp, "2026-08-11")).isNull();
        assertThat(daily(emp, "2026-08-12")).isNotNull();
    }

    @Test
    @DisplayName("MR03 当月请年假 1 天: 不计入请假统计 (leaveDays 0 / leaveMinutes 0), 日结仍为请假 (D3/G7)")
    void annualLeaveNotCountedAsLeave() {
        long emp = employee(fixedGroup());
        moveTo(emp, deptId);
        String session = account(emp);
        assertOk(post("/api/attendance/leave-balance/save",
                Map.of("employeeId", String.valueOf(emp), "leaveType", 5, "year", "2026", "grantedDays", 5)));
        long form = apply(session, Map.of("formType", 9, "leaveType", 5, "startDate", "2026-08-05",
                "endDate", "2026-08-05"), approverUserId);
        assertOk(approve(approverSession, form));
        for (String d : List.of("2026-08-03", "2026-08-04", "2026-08-06", "2026-08-07")) {
            day(emp, d, "09:00", "18:00");
        }
        assertOk(recalc(emp, "2026-08-03", "2026-08-07"));
        assertOk(recalcMonth(emp, 2026, 8));
        Map<String, Object> m = monthly(emp, 2026, 8);
        assertThat(new BigDecimal(String.valueOf(m.get("leaveDays")))).isEqualByComparingTo("0");
        assertThat(num(m, "leaveMinutes")).isEqualTo(0);
        assertThat(statusOn(emp, "2026-08-05")).isEqualTo(6);
        assertThat(num(daily(emp, "2026-08-05"), "leaveMinutes")).isEqualTo(450);
        assertThat(num(daily(emp, "2026-08-05"), "leaveType")).isEqualTo(5);
    }

    @Test
    @DisplayName("MR04 月报有加班时长: 周六加班 09:00–18:00 实打 10:00–16:00 → 入账 270 min 进月报 overtimeMinutes (C4 休息日 ∩ 卡 − 午休)")
    void monthlyCarriesOvertimeMinutes() {
        long emp = employee(fixedGroup());
        moveTo(emp, deptId);
        String session = account(emp);
        pin("2026-08-07 10:00:00");
        long form = apply(session, overtimeAt("2026-08-08", "09:00", "18:00"), approverUserId);
        pin("2026-08-10 09:00:00");
        day(emp, "2026-08-08", "10:00", "16:00");
        assertOk(approve(approverSession, form));
        day(emp, "2026-08-10", "09:00", "18:00");
        assertOk(recalc(emp, "2026-08-10", "2026-08-10"));
        assertOk(recalcMonth(emp, 2026, 8));
        assertThat(num(monthly(emp, 2026, 8), "overtimeMinutes")).isEqualTo(270);
        assertThat(creditedMinutes(emp)).containsExactly(270);
    }
}
