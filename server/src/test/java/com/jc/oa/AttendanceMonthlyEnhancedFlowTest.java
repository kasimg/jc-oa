package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 考勤月报增强刀 A 端到端验收 (任务计划-考勤月报增强-2026-11-13 §五 切片 1):
 * ① 早退 G1 计次打穿到月报「早退」列 (与迟到镜像对称);
 * ② 全假种聚合 leave_breakdown 落库并随读端点回显 (含年假, 事假出分钟);
 * ③ 缺日结指标读时派生 (日历应出勤 − 日结行数), 0 不占位。
 * 期望值单源计划 §3.1 例子表; 2026-07-06 为周一, 7 月工作日 23 天。
 */
class AttendanceMonthlyEnhancedFlowTest extends AttendanceTestSupport {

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

    /** 单人月明细响应 (GET /api/attendance/monthly; $.data.rows = AttendanceMonthlyDetailView) */
    private String detail(long empId, int year, int month) {
        String resp = get("/api/attendance/monthly?employeeId=" + empId
                + "&year=" + year + "&month=" + month);
        assertOk(resp);
        return resp;
    }

    private static List<Map<String, Object>> breakdownOf(String detailResp) {
        return JsonPath.parse(detailResp).read("$.data.rows.monthly.leaveBreakdown", List.class);
    }

    private static Map<String, Object> rowOf(List<Map<String, Object>> rows, int type) {
        return rows.stream().filter(r -> num(r, "type") == type).findFirst().orElseThrow();
    }

    private static String daysOf(Map<String, Object> row) {
        return String.valueOf(row.get("days"));
    }

    @Test
    @DisplayName("早退 G1: 三个工作日各早退 3 分 → 月报早退 1 次, 分钟 9 (旧口径会记 3 次)")
    void earlyStreakReachesMonthlyColumn() {
        long emp = employee(fixedGroup());
        for (String d : List.of("2026-07-06", "2026-07-07", "2026-07-08")) {
            day(emp, d, "09:00", "17:57");
        }
        assertOk(recalc(emp, "2026-07-06", "2026-07-08"));
        assertOk(recalcMonth(emp, 2026, 7));
        Map<String, Object> m = monthly(emp, 2026, 7);
        assertThat(num(m, "earlyCount")).isEqualTo(1);
        assertThat(num(m, "earlyMinutes")).isEqualTo(9);
    }

    @Test
    @DisplayName("早退 G1: 缺下班卡算断 (前连击作废), 镜像迟到缺上班卡口径")
    void missingOffCardBreaksEarlyStreak() {
        long emp = employee(fixedGroup());
        day(emp, "2026-07-06", "09:00", "17:57");
        day(emp, "2026-07-07", "09:00", null);
        day(emp, "2026-07-08", "09:00", "17:57");
        assertOk(recalc(emp, "2026-07-06", "2026-07-08"));
        assertOk(recalcMonth(emp, 2026, 7));
        assertThat(num(monthly(emp, 2026, 7), "earlyCount")).isZero();
    }

    /** 半天档刚好覆盖上午/下午时段的额度要求; 年假走授予, 调休走分钟账折入 (V201) */
    private void grantLeaveQuota(long emp) {
        assertOk(post("/api/attendance/leave-balance/save",
                Map.of("employeeId", String.valueOf(emp), "leaveType", 5, "year", "2026",
                        "grantedDays", 5)));
        assertOk(post("/api/attendance/leave-balance/adjust", Map.of("employeeId",
                String.valueOf(emp), "leaveType", 6, "statYear", 2026, "action", 1, "days", 1,
                "remark", "月报聚合测试折入调休")));
    }

    @Test
    @DisplayName("全假种聚合: 事假 240min + 年假 2 天 + 调休半天 + 病假半天 → breakdown 四行且年假不进算薪列")
    void leaveBreakdownCarriesAllTypes() {
        long emp = employee(fixedGroup());
        moveTo(emp, deptId);
        String session = account(emp);
        grantLeaveQuota(emp);
        // 事假 4 小时 (240min, 按小时申请须 60 分钟整数倍) 07-06
        assertOk(approve(approverSession, apply(session, Map.of("formType", 9, "leaveType", 1,
                "startDate", "2026-07-06", "endDate", "2026-07-06", "ext", "{\"hours\":4}"),
                approverUserId)));
        // 年假 2 天 07-07 ~ 07-08
        assertOk(approve(approverSession, apply(session, Map.of("formType", 9, "leaveType", 5,
                "startDate", "2026-07-07", "endDate", "2026-07-08"), approverUserId)));
        // 调休 07-09 下午半天; 病假 07-10 上午半天
        assertOk(approve(approverSession, apply(session, Map.of("formType", 9, "leaveType", 6,
                "startDate", "2026-07-09", "endDate", "2026-07-09", "startSlot", 2, "endSlot", 2),
                approverUserId)));
        assertOk(approve(approverSession, apply(session, Map.of("formType", 9, "leaveType", 2,
                "startDate", "2026-07-10", "endDate", "2026-07-10", "startSlot", 1, "endSlot", 1),
                approverUserId)));
        assertOk(recalc(emp, "2026-07-06", "2026-07-10"));
        assertOk(recalcMonth(emp, 2026, 7));

        List<Map<String, Object>> rows = breakdownOf(detail(emp, 2026, 7));
        assertThat(rows).hasSize(4);
        assertThat(num(rowOf(rows, 1), "minutes")).isEqualTo(240);
        assertThat(num(rowOf(rows, 5), "minutes")).isEqualTo(900);
        assertThat(new BigDecimal(daysOf(rowOf(rows, 5)))).isEqualByComparingTo("2");
        assertThat(new BigDecimal(daysOf(rowOf(rows, 6)))).isEqualByComparingTo("0.5");
        assertThat(new BigDecimal(daysOf(rowOf(rows, 2)))).isEqualByComparingTo("0.5");
        // 年假不进算薪契约列: leaveMinutes = 事假 240 + 调休 270 + 病假 180
        Map<String, Object> m = monthly(emp, 2026, 7);
        assertThat(num(m, "leaveMinutes")).isEqualTo(690);
        // V332 实出勤: 两个半天假各 0.5 (全天事假无时刻回落整天/年假均 0), 合计 1
        assertThat(new BigDecimal(String.valueOf(m.get("attendDays")))).isEqualByComparingTo("1");
    }

    @Test
    @DisplayName("V332 半天假: 7/6 下午请假上午正常打卡 → 月报实出勤 0.5 + 请假 0.5 = 应出勤 1 (守恒)")
    void halfDayLeaveCountsHalfAttend() {
        long emp = employee(fixedGroup());
        moveTo(emp, deptId);
        String session = account(emp);
        assertOk(approve(approverSession, apply(session, Map.of("formType", 9, "leaveType", 2,
                "startDate", "2026-07-06", "endDate", "2026-07-06", "startSlot", 2, "endSlot", 2),
                approverUserId)));
        day(emp, "2026-07-06", "09:00", "12:00");
        assertOk(recalc(emp, "2026-07-06", "2026-07-06"));
        assertOk(recalcMonth(emp, 2026, 7));
        Map<String, Object> m = monthly(emp, 2026, 7);
        BigDecimal attend = new BigDecimal(String.valueOf(m.get("attendDays")));
        BigDecimal leave = new BigDecimal(String.valueOf(m.get("leaveDays")));
        assertThat(attend).isEqualByComparingTo("0.5");
        assertThat(leave).isEqualByComparingTo("0.5");
        assertThat(num(m, "shouldDays")).isEqualTo(23);
        assertThat(num(m, "absentDays")).isEqualTo(22);
        assertThat(attend.add(leave).add(BigDecimal.valueOf(num(m, "absentDays"))))
                .isEqualByComparingTo("23");
    }

    @Test
    @DisplayName("缺日结: 全月重算后 0; 组工作日扩容为周一~六后 日历多出 4 个周六 → 明细 missingDays 4")
    void missingDaysDerivedFromCalendar() {
        long groupId = fixedGroup();
        long emp = employee(groupId);
        assertOk(recalc(emp, "2026-07-01", "2026-07-31"));
        assertOk(recalcMonth(emp, 2026, 7));
        assertThat(JsonPath.parse(detail(emp, 2026, 7))
                .read("$.data.rows.missingDays", Integer.class)).isZero();
        // 日历扩容 (周一~六 = bit0..bit5 = 63) 但日结未重算 → 4 个周六 (7/4 7/11 7/18 7/25) 缺行
        jdbc.update("update hros_att_group set workdays = 63 where id = ?", groupId);
        assertThat(JsonPath.parse(detail(emp, 2026, 7))
                .read("$.data.rows.missingDays", Integer.class)).isEqualTo(4);
    }
}
