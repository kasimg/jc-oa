package com.jc.oa;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 刀 E 日级调整层集成 (设计定案 21/22): adjustDay 四闸/最新一条生效/重算最高优先输入/
 * 值域拒请假/整天假不覆盖/封账与已确认月拒/setDayShift 包装/留痕读口/月报聚合刷新。
 * 公司标准班 09:00–18:00 午休 12:00–13:30 宽限 0; 2026-11-09 为周一, 2026-11-14 为周六, 2026-07-06 为周一。
 */
class AttendanceDayAdjustFlowTest extends AttendanceTestSupport {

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

    /** 状态层调整请求体 (emp + 日 + 值 + 理由) */
    private static Map<String, Object> adjustBody(long empId, String date, int value, String reason) {
        return Map.of("employeeId", String.valueOf(empId), "date", date,
                "value", value, "reason", reason);
    }

    private String adjustDay(long empId, String date, int value, String reason) {
        return post("/api/attendance/daily-adjust/set", adjustBody(empId, date, value, reason));
    }

    /** 排班层换班请求体 (shiftId 空 = 清班) */
    private String setDayShift(long empId, String date, Long shiftId) {
        return post("/api/attendance/day-shift/set", Map.of("employeeId", String.valueOf(empId),
                "date", date, "shiftId", shiftId == null ? "" : String.valueOf(shiftId)));
    }

    /** 列表读端点口径: $.data.rows 直是数组 (plainRows); schedules 同列表壳 */
    private List<Map<String, Object>> adjustLogs(long empId, String date) {
        return plainRows(get("/api/attendance/daily-adjust/logs?employeeId=" + empId + "&date=" + date));
    }

    private List<Map<String, Object>> scheduleRows(long empId, String date) {
        return rows(get("/api/attendance/schedules?from=" + date + "&to=" + date + "&employeeId=" + empId));
    }

    @Test
    @DisplayName("调整生效: 旷工日调「免计正常」→ 日结翻正常 + 快照留痕 + 月报聚合自动刷新")
    void adjustOverridesDerivedStatus() {
        long emp = employee(fixedGroup());
        // 无卡 → 旷工 (5)
        assertOk(recalc(emp, "2026-11-09", "2026-11-09"));
        assertThat(statusOn(emp, "2026-11-09")).isEqualTo(5);
        // adjust 落行 → 该人该日自动重算 + 月报刷新 (全程不手动 recalc)
        assertOk(adjustDay(emp, "2026-11-09", 3, "入职当日录入延迟，全天在岗"));
        assertThat(statusOn(emp, "2026-11-09")).isEqualTo(1);
        Map<String, Object> daily = daily(emp, "2026-11-09");
        assertThat(num(daily, "lateMinutes")).isEqualTo(0);
        assertThat(num(daily, "earlyMinutes")).isEqualTo(0);
        assertThat(num(monthly(emp, 2026, 11), "absentDays")).isEqualTo(0);
        assertThat(new BigDecimal(String.valueOf(monthly(emp, 2026, 11).get("attendDays"))))
                .isEqualByComparingTo("1");
        // 留痕: 快照原派生值 = 5 (旷工), source = 1 手改
        List<Map<String, Object>> logs = adjustLogs(emp, "2026-11-09");
        assertThat(logs).hasSize(1);
        assertThat(num(logs.get(0), "adjustValue")).isEqualTo(3);
        assertThat(num(logs.get(0), "derivedStatus")).isEqualTo(5);
        assertThat(num(logs.get(0), "source")).isEqualTo(1);
        assertThat(logs.get(0).get("reason")).isEqualTo("入职当日录入延迟，全天在岗");
    }

    @Test
    @DisplayName("最新一条生效: 免计正常再改缺勤 → 旷工; 追加新行不覆盖旧行 (append-only)")
    void latestAdjustWins() {
        long emp = employee(fixedGroup());
        assertOk(adjustDay(emp, "2026-11-09", 3, "忘打卡，核实全天在岗"));
        assertThat(statusOn(emp, "2026-11-09")).isEqualTo(1);
        assertOk(adjustDay(emp, "2026-11-09", 4, "复核确认当日未出勤"));
        assertThat(statusOn(emp, "2026-11-09")).isEqualTo(5);
        List<Map<String, Object>> logs = adjustLogs(emp, "2026-11-09");
        assertThat(logs).hasSize(2);
        // 倒序: 最新在前; 快照 = 落行时的原派生值 (第二条落时第一条已生效 = 正常)
        assertThat(num(logs.get(0), "adjustValue")).isEqualTo(4);
        assertThat(num(logs.get(0), "derivedStatus")).isEqualTo(1);
        // 首条落行时当日无日结行 (快照 null 折 0) —— 调整前置重算由落行触发链兜底
        assertThat(num(logs.get(1), "adjustValue")).isEqualTo(3);
        assertThat(num(logs.get(1), "derivedStatus")).isEqualTo(0);
    }

    @Test
    @DisplayName("重算恒最高输入: adjust 后补打迟到卡重算, 判罚仍被 adjust 收口 (纯函数重放同账)")
    void adjustWinsOnRecalc() {
        long emp = employee(fixedGroup());
        assertOk(adjustDay(emp, "2026-11-09", 3, "忘打卡，核实全天在岗"));
        assertThat(statusOn(emp, "2026-11-09")).isEqualTo(1);
        // 后补当日卡 (10:30 迟到) + 手动重算: 引擎重放, adjust 恒最高
        day(emp, "2026-11-09", "10:30", "18:00");
        assertOk(recalc(emp, "2026-11-09", "2026-11-09"));
        assertThat(statusOn(emp, "2026-11-09")).isEqualTo(1);
        assertThat(num(daily(emp, "2026-11-09"), "lateMinutes")).isEqualTo(0);
    }

    @Test
    @DisplayName("四闸: 理由必填 ATT-1097 / 值域拒 (6=请假族语义与 99) ATT-1096 / V292 已确认月可调整 (重算回未确认)")
    void adjustGates() {
        long emp = employee(fixedGroup());
        // 理由必填: HTTP 面空白由 DTO @NotBlank 拦 (格式类, 三层边界第一层 = COMMON-0001);
        // ATT-1097 是 Facade 直调面 (审批回写 source=approval) 的闸, HTTP 不可达不硬造用例
        assertThat(code(adjustDay(emp, "2026-11-09", 3, "  "))).isEqualTo("COMMON-0001");
        assertThat(code(adjustDay(emp, "2026-11-09", 6, "请假不走调整"))).isEqualTo("ATT-1096");
        assertThat(code(adjustDay(emp, "2026-11-09", 99, "值域外"))).isEqualTo("ATT-1096");
        // V292 D14: 未封账期间确认不锁日调整; 调整触发的月报重算把该员工打回未确认
        assertOk(recalc(emp, "2026-11-09", "2026-11-09"));
        assertOk(recalcMonth(emp, 2026, 11));
        assertOk(post("/api/attendance/monthly/confirm", ymOf(emp, 2026, 11)));
        assertOk(adjustDay(emp, "2026-11-09", 3, "确认月照常调整"));
        assertThat(num(monthly(emp, 2026, 11), "confirmStatus")).isZero();
    }

    @Test
    @DisplayName("封账月拒 (ATT-1082): 封账后调整不落行不翻案")
    void sealedMonthRejected() {
        long groupId = fixedGroup();
        long emp = employee(groupId);
        day(emp, "2026-07-06", "10:00", "18:00");
        assertOk(recalc(emp, "2026-07-06", "2026-07-06"));
        assertOk(recalcMonth(emp, 2026, 7));
        assertOk(post("/api/attendance/monthly/confirm", ymOf(emp, 2026, 7)));
        assertOk(seal(groupId, 2026, 7));
        assertThat(code(adjustDay(emp, "2026-07-06", 3, "封账后拒"))).isEqualTo("ATT-1082");
        // 日结不翻案 (迟到 2)
        assertThat(statusOn(emp, "2026-07-06")).isEqualTo(2);
        assertThat(adjustLogs(emp, "2026-07-06")).isEmpty();
    }

    @Test
    @DisplayName("整天请假日 adjust 不覆盖 (假账不动): 已批假单日 status=6, 调整后仍 6")
    void leaveDayNeverOverridden() {
        long emp = employee(fixedGroup());
        moveTo(emp, deptId);
        String session = account(emp);
        long formId = apply(session, Map.of("formType", 9, "leaveType", 1,
                "startDate", "2026-11-09", "endDate", "2026-11-09", "ext", "{\"hours\":7}"),
                approverUserId);
        assertOk(approve(approverSession, formId));
        assertOk(recalc(emp, "2026-11-09", "2026-11-09"));
        assertThat(statusOn(emp, "2026-11-09")).isEqualTo(6);
        // adjust 值域合法但目标日是整天假冲抵日 → 引擎不覆盖 (留痕照落, 重算时假账优先)
        assertOk(adjustDay(emp, "2026-11-09", 3, "假单冲抵日不判罚"));
        assertThat(statusOn(emp, "2026-11-09")).isEqualTo(6);
    }

    @Test
    @DisplayName("setDayShift: 排班制组设班落排班行 + 固定班组拒 ATT-1077 + 锁月拒 ATT-1082 + 清班")
    void setDayShiftWrapsSchedule() {
        // 锁月段用已结束月 (ATT-1094 只封已结束月): 2026-07-11 为周六
        long shiftId = stdShift();
        long scheduledGroup = group(shiftId, 2, MON_TO_FRI);
        long emp = employee(scheduledGroup);
        assertOk(setDayShift(emp, "2026-07-11", shiftId));
        assertThat(scheduleRows(emp, "2026-07-11")).hasSize(1);
        // 清班 (shiftId 空)
        assertOk(setDayShift(emp, "2026-07-11", null));
        assertThat(scheduleRows(emp, "2026-07-11")).isEmpty();
        // 固定班组拒 (ATT-1077 排班制组闸, 包装不旁路)
        long fixedEmp = employee(fixedGroup());
        assertThat(code(setDayShift(fixedEmp, "2026-07-11", shiftId))).isEqualTo("ATT-1077");
        // 锁月拒 (封账闸同款): 排班制组先落 7-06 排班才有班次锚 (无排班日 = 休清行, 无日结行封不了账)
        assertOk(setDayShift(emp, "2026-07-06", shiftId));
        assertOk(recalc(emp, "2026-07-06", "2026-07-06"));
        assertOk(recalcMonth(emp, 2026, 7));
        assertOk(post("/api/attendance/monthly/confirm", ymOf(emp, 2026, 7)));
        assertOk(seal(scheduledGroup, 2026, 7));
        assertThat(code(setDayShift(emp, "2026-07-11", shiftId))).isEqualTo("ATT-1082");
    }

    @Test
    @DisplayName("setDayShift: 旷工日清班为休息后自动重算清除旧旷工日结并刷新未封账月报")
    void setDayShiftToRestClearsAbsentDaily() {
        long shiftId = stdShift();
        long scheduledGroup = group(shiftId, 2, MON_TO_FRI);
        long emp = employee(scheduledGroup);
        // 设班无打卡 → 日结旷工 (status = 5)
        assertOk(setDayShift(emp, "2026-07-06", shiftId));
        assertThat(statusOn(emp, "2026-07-06")).isEqualTo(5);
        // 调成休息 (shiftId 空) → 排班清除且旧旷工日结同步删除
        assertOk(setDayShift(emp, "2026-07-06", null));
        assertThat(scheduleRows(emp, "2026-07-06")).isEmpty();
        assertThat(statusOn(emp, "2026-07-06")).isNull();
    }
}
