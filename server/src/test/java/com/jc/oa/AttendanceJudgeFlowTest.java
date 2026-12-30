package com.jc.oa;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 考勤日结判定与月报回归 (排班打卡联动测试 DJ / MR 回归类): 公司标准班 (上班区间 + 午休, 宽限 0) 下
 * 准时 / 秒截断 / 迟到 / 早退 / 缺卡 / 旷工 / 多次打卡 / 段号越界 / 宽限 / 未来日 / 休息日, 月报汇总与封账。
 * 规则差距类 (迟到连续计次、同日多异常等) 不在此 —— 现状不满足, 验收见接口套件 server/tests/att-schedule-punch。
 */
class AttendanceJudgeFlowTest extends AttendanceTestSupport {

    private static final String DAY = "2026-07-06";

    @ParameterizedTest(name = "{0}")
    @CsvSource(nullValues = "-", value = {
        "DJ01 准时, 09:00:00, 18:00:00, 1, 0, 0",
        "DJ02 秒截断 09:00:59 准时, 09:00:59, 18:00:00, 1, 0, 0",
        "DJ04 迟到 5 分, 09:05:00, 18:00:00, 2, 5, 0",
        "DJ05 迟到 120 分不算旷工, 11:00:00, 18:00:00, 2, 120, 0",
        "DJ06 早退 1 分, 09:00:00, 17:59:00, 3, 0, 1",
        "DJ08 只有上班卡, 09:00:00, -, 4, -1, -1",
        "DJ09 只有下班卡, -, 18:00:00, 4, -1, -1",
        "DJ10 无卡无假, -, -, 5, -1, -1"})
    void dailyJudgement(String name, String in, String out, int status, int late, int early) {
        long emp = employee(fixedGroup());
        day(emp, DAY, in, out);
        assertOk(recalc(emp, DAY, DAY));
        Map<String, Object> row = daily(emp, DAY);
        assertThat(num(row, "status")).as(name).isEqualTo(status);
        if (late >= 0) {
            assertThat(num(row, "lateMinutes")).as(name).isEqualTo(late);
            assertThat(num(row, "earlyMinutes")).as(name).isEqualTo(early);
        }
    }

    @Test
    @DisplayName("DJ12 一天多次打卡: 取最早上班、最晚下班")
    void multiplePunchesEarliestLatest() {
        long emp = employee(fixedGroup());
        day(emp, DAY, "08:50", "17:30");
        day(emp, DAY, "09:10", "18:05");
        assertOk(recalc(emp, DAY, DAY));
        assertThat(statusOn(emp, DAY)).isEqualTo(1);
    }

    @Test
    @DisplayName("DJ13 段号越界卡不参与判定 (V220 单窗口): 只打段 2 上下班卡 = 缺卡")
    void outOfRangeStagePunchIgnored() {
        long std = shift(Map.of("workStart", "09:00", "workEnd", "18:00", "restStart", "12:00",
                "restEnd", "13:00", "graceMinutes", 0));
        long emp = employee(group(std, 1, MON_TO_FRI));
        for (String[] p : new String[][] {{"1", "09:00:00", "2"}, {"2", "18:00:00", "2"}}) {
            assertOk(post("/api/attendance/punch/record", Map.of("employeeId", String.valueOf(emp),
                    "punchType", Integer.parseInt(p[0]), "punchedAt", DAY + " " + p[1], "stageNo", Integer.parseInt(p[2]))));
        }
        assertOk(recalc(emp, DAY, DAY));
        assertThat(statusOn(emp, DAY)).isEqualTo(4);
    }

    @Test
    @DisplayName("DJ14 宽限 5 分钟: 迟到 5 分不算; 6 分记总分钟 6")
    void graceMinutes() {
        long g5 = shift(Map.of("workStart", "09:00", "workEnd", "18:00", "restStart", "12:00", "restEnd", "13:00", "graceMinutes", 5));
        long emp = employee(group(g5, 1, MON_TO_FRI));
        day(emp, "2026-07-06", "09:05", "18:00");
        day(emp, "2026-07-07", "09:06", "18:00");
        assertOk(recalc(emp, "2026-07-06", "2026-07-07"));
        assertThat(statusOn(emp, "2026-07-06")).isEqualTo(1);
        Map<String, Object> d7 = daily(emp, "2026-07-07");
        assertThat(num(d7, "status")).isEqualTo(2);
        assertThat(num(d7, "lateMinutes")).isEqualTo(6);
    }

    @Test
    @DisplayName("DJ15 拨钟到 07-08: 重算 07-07~07-09, 未来日 07-09 不出行, 今天与过去出行")
    void futureDateSkipped() {
        pin("2026-07-08 12:00:00");
        long emp = employee(fixedGroup());
        assertOk(recalc(emp, "2026-07-07", "2026-07-09"));
        assertThat(daily(emp, "2026-07-07")).isNotNull();
        assertThat(daily(emp, "2026-07-08")).isNotNull();
        assertThat(daily(emp, "2026-07-09")).isNull();
    }

    @Test
    @DisplayName("DJ18 固定组周六有打卡、无加班单: 不出日结行")
    void restDayPunchNoRow() {
        long emp = employee(fixedGroup());
        day(emp, "2026-07-11", "09:00", "18:00");
        assertOk(recalc(emp, "2026-07-11", "2026-07-11"));
        assertThat(daily(emp, "2026-07-11")).isNull();
    }

    @Test
    @DisplayName("MR01/MR05/MR07 月报: 计数与日结一致; V292 确认不锁重算 (重算回未确认); V222 关口全月结算 (无卡无假工作日补旷工行)")
    void monthlyAggregateAndSeal() {
        long emp = employee(fixedGroup());
        day(emp, "2026-07-01", "09:00", "18:00");
        day(emp, "2026-07-02", "09:10", "18:00");
        day(emp, "2026-07-03", "09:00", "17:50");
        day(emp, "2026-07-06", "09:00", null);
        assertOk(recalc(emp, "2026-07-01", "2026-07-07"));
        assertOk(recalcMonth(emp, 2026, 7));
        Map<String, Object> m = monthly(emp, 2026, 7);
        assertThat(num(m, "lateCount")).isEqualTo(1);
        assertThat(num(m, "earlyCount")).isEqualTo(1);
        assertThat(num(m, "missCardCount")).isEqualTo(1);
        // V222 统一结算: 月报重算前置全月日结重算, 造数只到 07-07 → 其余 19 个工作日无卡无假补旷工
        assertThat(num(m, "absentDays")).isEqualTo(19);
        assertThat(num(m, "shouldDays")).isEqualTo(23);
        assertThat(new BigDecimal(String.valueOf(m.get("attendDays")))).isEqualByComparingTo("4");
        Map<String, Object> ym = Map.of("employeeId", String.valueOf(emp), "year", "2026", "month", "7");
        assertOk(post("/api/attendance/monthly/confirm", ym));
        assertOk(recalcMonth(emp, 2026, 7));
        assertThat(num(monthly(emp, 2026, 7), "confirmStatus")).isZero();
        assertThat(jdbc.queryForObject("select confirmed_by from hros_att_monthly "
                + "where employee_id = ? and stat_year = 2026 and stat_month = 7 and deleted = false",
                Object.class, emp)).isNull();
        assertOk(post("/api/attendance/monthly/confirm", ym));
        assertOk(post("/api/attendance/monthly/cancel-confirm", ym));
        assertOk(recalcMonth(emp, 2026, 7));
    }

    @Test
    @DisplayName("F3/SC13 排班员工打两次卡: 按当天班次判正常, 不按组默认班次误判缺卡")
    void scheduledEmployeeJudgedByDayShift() {
        long groupShift = shift(Map.of("workStart", "09:00", "workEnd", "18:00", "restStart", "12:00",
                "restEnd", "13:00", "graceMinutes", 0));
        long early = shift(Map.of("workStart", "07:00", "workEnd", "15:00", "restStart", "12:00",
                "restEnd", "13:00", "graceMinutes", 0));
        long emp = employee(group(groupShift, 2, MON_TO_FRI));
        assertOk(post("/api/attendance/schedule/set", Map.of("employeeId", String.valueOf(emp),
                "startDate", DAY, "shiftId", String.valueOf(early))));
        day(emp, DAY, "07:00", "15:00");
        assertOk(recalc(emp, DAY, DAY));
        assertThat(statusOn(emp, DAY)).isEqualTo(1);
    }

    @Test
    @DisplayName("F3 补录打卡按当天班次推班段: 排班当天班次只打两次卡即可")
    void punchStageDerivesFromDayShift() {
        long groupShift = shift(Map.of("workStart", "09:00", "workEnd", "18:00", "restStart", "12:00",
                "restEnd", "13:00", "graceMinutes", 0));
        long early = shift(Map.of("workStart", "07:00", "workEnd", "15:00", "restStart", "12:00",
                "restEnd", "13:00", "graceMinutes", 0));
        long emp = employee(group(groupShift, 2, MON_TO_FRI));
        assertOk(post("/api/attendance/schedule/set", Map.of("employeeId", String.valueOf(emp),
                "startDate", DAY, "shiftId", String.valueOf(early))));
        day(emp, DAY, "07:00", "15:00");
        assertOk(recalc(emp, DAY, DAY));
        assertThat(statusOn(emp, DAY)).isEqualTo(1);
    }

    // ==== V222 G3 半天假另半天按卡判 (统一结算拍板: 造数仿模拟套件审批链) ====

    private String leaveApproverSession;
    private long leaveApproverUserId;

    /** 审批链环境: 负责人员工 + 其-led 部门 + 被测员工入部 (单日假 ≤3 天负责人终审) */
    private long employeeWithLeave(long emp) {
        long approverEmp = employee(null);
        leaveApproverSession = account(approverEmp);
        leaveApproverUserId = userIdOf(approverEmp);
        moveTo(emp, deptLedBy(approverEmp));
        assertOk(post("/api/attendance/leave-balance/save", Map.of("employeeId", String.valueOf(emp),
                "leaveType", 5, "year", "2026", "grantedDays", 3)));
        return emp;
    }

    /** 单日年假审批通过 (slot 对 = 1上午档 / 2下午起档 / null 整天) */
    private void approvedLeaveOfDay(long emp, String date, Integer slot) {
        Map<String, Object> form = new HashMap<>(Map.of("formType", 9, "leaveType", 5,
                "startDate", date, "endDate", date));
        if (slot != null) {
            form.put("startSlot", slot);
            form.put("endSlot", slot);
        }
        long formId = apply(account(emp), form, leaveApproverUserId);
        assertOk(approve(leaveApproverSession, formId));
    }

    @Test
    @DisplayName("G3 上午假 (V222): 下午不打卡=缺卡不判旷工/请假; 返岗齐卡=正常; 返岗迟到按午休止锚")
    void halfDayLeaveOtherHalfJudged() {
        // 场景1: 上午假 + 无卡 → 缺卡 (半天假批着, 不判旷工 5 / 不判请假 6)
        long absent = employeeWithLeave(employee(fixedGroup()));
        approvedLeaveOfDay(absent, DAY, 1);
        assertOk(recalc(absent, DAY, DAY));
        assertThat(statusOn(absent, DAY)).isEqualTo(4);
        // 场景2: 返岗 13:30 (= 午休止锚) 上班 + 18:00 下班 → 正常
        long normal = employeeWithLeave(employee(fixedGroup()));
        approvedLeaveOfDay(normal, DAY, 1);
        punch(normal, 1, DAY + " 13:30:00");
        punch(normal, 2, DAY + " 18:00:00");
        assertOk(recalc(normal, DAY, DAY));
        assertThat(statusOn(normal, DAY)).isEqualTo(1);
        // 场景3: 返岗 14:30 打上班 → 迟到锚 = 午休止 13:30, 迟到 60 分钟 (不再按上班 09:00 判 5.5h)
        long late = employeeWithLeave(employee(fixedGroup()));
        approvedLeaveOfDay(late, DAY, 1);
        punch(late, 1, DAY + " 14:30:00");
        punch(late, 2, DAY + " 18:00:00");
        assertOk(recalc(late, DAY, DAY));
        assertThat(statusOn(late, DAY)).isEqualTo(2);
        Map<String, Object> row = daily(late, DAY);
        assertThat(num(row, "lateMinutes")).isEqualTo(60);
    }

    @Test
    @DisplayName("G3 下午假离岗与整天假清零 (V222): 离岗卡免罚早退=正常; 整天假打卡仍 6 且迟到早退分钟清零")
    void pmLeaveAndFullDayZeroing() {
        // 场景4: 起始日下午假 + 上午照常 + 中午 12:30 离岗下班卡 → 正常 (免卡段 4, 离岗不判早退)
        long off = employeeWithLeave(employee(fixedGroup()));
        approvedLeaveOfDay(off, DAY, 2);
        punch(off, 1, DAY + " 09:00:00");
        punch(off, 2, DAY + " 12:30:00");
        assertOk(recalc(off, DAY, DAY));
        assertThat(statusOn(off, DAY)).isEqualTo(1);
        // 场景5: 整天假 + 照打上下班卡 → 恒请假 6, 迟到早退分钟清零 (V222 不再存死数据)
        long full = employeeWithLeave(employee(fixedGroup()));
        approvedLeaveOfDay(full, DAY, null);
        punch(full, 1, DAY + " 10:30:00");
        punch(full, 2, DAY + " 16:00:00");
        assertOk(recalc(full, DAY, DAY));
        assertThat(statusOn(full, DAY)).isEqualTo(6);
        Map<String, Object> row = daily(full, DAY);
        assertThat(num(row, "lateMinutes")).isEqualTo(0);
        assertThat(num(row, "earlyMinutes")).isEqualTo(0);
    }
}
