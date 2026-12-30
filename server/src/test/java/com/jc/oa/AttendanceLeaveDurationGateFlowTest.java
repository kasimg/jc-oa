package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 请假时长闸与试算 (刀B「请假时长与额度统一」2026-11-06): 算出 0 拒 APR-1126、未挂组拒 APR-1127
 * (用户拍板先挂组)、半天按实际段、试算端点; 存量在途单批准不回滚不扣 (回写防线)。
 */
class AttendanceLeaveDurationGateFlowTest extends AttendanceLeaveFormTestSupport {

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

    private String applyLeave(Who who, int leaveType, String from, String to, String hours) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", 9);
        body.put("reason", "请假闸测试");
        body.put("leaveType", leaveType);
        body.put("startDate", from);
        body.put("endDate", to);
        if (hours != null) {
            body.put("ext", "{\"hours\":" + hours + "}");
        }
        body.put("approverUserIds", List.of(String.valueOf(approverUserId)));
        return postAs(who.session(), "/api/approval/form/apply", body);
    }

    private String applySlots(Who who, String date, int startSlot, int endSlot) {
        return postAs(who.session(), "/api/approval/form/apply", Map.of("formType", 9, "leaveType", 5,
                "reason", "时段测试", "startDate", date, "endDate", date, "startSlot", startSlot, "endSlot", endSlot,
                "approverUserIds", List.of(String.valueOf(approverUserId))));
    }

    private void grant(long emp, int leaveType, int days) {
        assertOk(post("/api/attendance/leave-balance/save", Map.of("employeeId",
                String.valueOf(emp), "leaveType", leaveType, "year", "2026", "grantedDays", days)));
    }

    private BigDecimal remaining(long emp, int type) {
        return rows(get("/api/attendance/leave-balances?year=2026&employeeId=" + emp)).stream()
                .filter(r -> ((Number) r.get("leaveType")).intValue() == type)
                .map(r -> new BigDecimal(String.valueOf(r.get("remainingDays")))).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("B2 零时长拦截: 周六请年假 (全休息日折 0) → 发起即拒 APR-1126")
    void leaveZeroDurationOnRestDayRejected() {
        Who a = applicant(fixedGroup());
        grant(a.emp(), 5, 5);
        assertThat(code(applyLeave(a, 5, "2026-08-08", "2026-08-08", null))).isEqualTo("APR-1126");
    }

    @Test
    @DisplayName("未挂考勤组: 年假与事假都拒 APR-1127 (先挂组); 试算返回 hasGroup=false 全零")
    void leaveWithoutGroupRejected() {
        long emp = employee(null);
        Who b = new Who(emp, account(emp));
        assertThat(code(applyLeave(b, 5, "2026-08-05", "2026-08-05", null))).isEqualTo("APR-1127");
        assertThat(code(applyLeave(b, 1, "2026-08-05", "2026-08-05", "2"))).isEqualTo("APR-1127");
        String estimate = getAs(b.session(), "/api/attendance/self/leave-estimate?start=2026-08-05&end=2026-08-05");
        assertThat(dataValue(estimate, "rows.hasGroup")).isEqualTo("false");
        assertThat(new BigDecimal(dataValue(estimate, "rows.hours"))).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("B2 手填小时也拦: 周六事假 2 小时 → APR-1126 (区间没有出勤日)")
    void personalLeaveOnRestDayRejected() {
        Who a = applicant(fixedGroup());
        assertThat(code(applyLeave(a, 1, "2026-08-08", "2026-08-08", "2"))).isEqualTo("APR-1126");
    }

    @Test
    @DisplayName("B1 半天按实际段: 单日下午半天 = 下午实际 4.5 小时; 同一天下午起上午止仍拒 APR-1071")
    void invertedSlotRejectedAndHalfDayActual() {
        Who a = applicant(fixedGroup());
        grant(a.emp(), 5, 5);
        assertThat(code(applySlots(a, "2026-08-05", 2, 1))).isEqualTo("APR-1071");
        String half = applySlots(a, "2026-08-05", 2, 2);
        assertOk(half);
        assertThat(new BigDecimal(dataValue(half, "form.durationHours"))).isEqualByComparingTo("4.5");
    }

    @Test
    @DisplayName("B4 试算端点: 周一全天 7.5h/1 天; 周五至下周一 15h/2 天 (自然 4 天含休息日 2); 周六 0")
    void leaveEstimateEndpoint() {
        Who a = applicant(fixedGroup());
        String monday = getAs(a.session(), "/api/attendance/self/leave-estimate?start=2026-08-03&end=2026-08-03");
        assertThat(new BigDecimal(dataValue(monday, "rows.hours"))).isEqualByComparingTo("7.5");
        assertThat(new BigDecimal(dataValue(monday, "rows.days"))).isEqualByComparingTo("1");
        assertThat(number(monday, "rows.naturalDays")).isEqualTo(1);
        assertThat(number(monday, "rows.restDays")).isEqualTo(0);
        String friToMon = getAs(a.session(), "/api/attendance/self/leave-estimate?start=2026-08-07&end=2026-08-10");
        assertThat(new BigDecimal(dataValue(friToMon, "rows.hours"))).isEqualByComparingTo("15");
        assertThat(new BigDecimal(dataValue(friToMon, "rows.days"))).isEqualByComparingTo("2");
        assertThat(number(friToMon, "rows.naturalDays")).isEqualTo(4);
        assertThat(number(friToMon, "rows.restDays")).isEqualTo(2);
        String saturday = getAs(a.session(), "/api/attendance/self/leave-estimate?start=2026-08-08&end=2026-08-08");
        assertThat(new BigDecimal(dataValue(saturday, "rows.hours"))).isEqualByComparingTo("0");
        assertThat(number(saturday, "rows.restDays")).isEqualTo(1);
    }

    @Test
    @DisplayName("试算防呆: 自然日跨度超上限 → 拒绝防读端点逐日查库 (镜像审批发起口 APR-1083, 自持码 ATT-1095 文案同句)")
    void estimateOverSpanLimitRejected() {
        Who a = applicant(fixedGroup());
        String resp = getAs(a.session(),
                "/api/attendance/self/leave-estimate?start=2026-01-01&end=2026-12-31");
        assertThat(code(resp)).isEqualTo("ATT-1095");
        assertThat(JsonPath.parse(resp).read("$.message", String.class))
                .isEqualTo("时长折算失败: 起止日期超出可折算范围");
    }


    @Test
    @DisplayName("F4/MD07 未挂组员工: 发起即拒 APR-1127; 存量在途单批准仍通过不回滚 (ATT-1033 不再炸), 余额不扣")
    void leaveForEmployeeWithoutGroup() {
        long emp = employee(null);
        moveTo(emp, deptId);
        Who a = new Who(emp, account(emp));
        grant(a.emp(), 5, 5);
        assertThat(code(applyLeave(a, 5, "2026-08-05", "2026-08-05", null))).isEqualTo("APR-1127");
        long form = insertLeaveForm(emp, approverUserId, 5, "2026-08-05", "2026-08-05");
        assertOk(approve(approverSession, form));
        assertThat(formStatus(form)).isEqualTo(2);
        assertThat(remaining(a.emp(), 5)).isEqualByComparingTo("5");
    }

    @Test
    @DisplayName("F2 排班员工: 未排班的工作日按组日历扣 1 天; 排过又清成休息的日子发起即拒, 存量单批准也不扣")
    void scheduledLeaveFallsBackToGroupCalendar() {
        long std = stdShift();
        Who a = applicant(group(std, 2, MON_TO_FRI));
        grant(a.emp(), 5, 5);
        assertOk(approve(approverSession, Long.parseLong(dataValue(applyLeave(a, 5, "2026-08-12", "2026-08-12", null), "form.id"))));
        assertThat(remaining(a.emp(), 5)).isEqualByComparingTo("4");
        assertOk(post("/api/attendance/schedule/set", Map.of("employeeId", String.valueOf(a.emp()),
                "startDate", "2026-08-13", "shiftId", String.valueOf(std))));
        assertOk(post("/api/attendance/schedule/set", Map.of("employeeId", String.valueOf(a.emp()), "startDate", "2026-08-13")));
        assertThat(code(applyLeave(a, 5, "2026-08-13", "2026-08-13", null))).isEqualTo("APR-1126");
        long legacy = insertLeaveForm(a.emp(), approverUserId, 5, "2026-08-13", "2026-08-13");
        assertOk(approve(approverSession, legacy));
        assertThat(remaining(a.emp(), 5)).isEqualByComparingTo("4");
    }

    @Test
    @DisplayName("V301 全天事假可请: 工时 7.5h 过容量+粒度闸 (min_minutes=30, 450%30=0); raw 9h 仍超容量拒")
    void personalFullDayWorkingHoursPasses() {
        Who a = applicant(fixedGroup());
        assertOk(applyLeave(a, 1, "2026-08-05", "2026-08-05", "7.5"));
        assertThat(code(applyLeave(a, 1, "2026-08-05", "2026-08-05", "9"))).isEqualTo("APR-1125");
    }

    @Test
    @DisplayName("V301 事假时段工时精算: 满班 09:00~18:00=7.5h (扣午休); 上午 09:00~12:00=3h; 恰午休 12:00~13:30=0h")
    void personalWindowWorkingTimeEstimate() {
        Who a = applicant(fixedGroup());
        String full = getAs(a.session(), "/api/attendance/self/leave-estimate?start=2026-08-05&end=2026-08-05&startTime=09:00&endTime=18:00");
        assertThat(new BigDecimal(dataValue(full, "rows.hours"))).isEqualByComparingTo("7.5");
        String morning = getAs(a.session(), "/api/attendance/self/leave-estimate?start=2026-08-05&end=2026-08-05&startTime=09:00&endTime=12:00");
        assertThat(new BigDecimal(dataValue(morning, "rows.hours"))).isEqualByComparingTo("3");
        String lunch = getAs(a.session(), "/api/attendance/self/leave-estimate?start=2026-08-05&end=2026-08-05&startTime=12:00&endTime=13:30");
        assertThat(new BigDecimal(dataValue(lunch, "rows.hours"))).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("V301 窗口精算跨休息日: 周五~周一仅出勤日工时 15h (周六日跳); 无时刻回退半天档守恒")
    void personalWindowCrossRestDays() {
        Who a = applicant(fixedGroup());
        String span = getAs(a.session(), "/api/attendance/self/leave-estimate?start=2026-08-07&end=2026-08-10&startTime=09:00&endTime=18:00");
        assertThat(new BigDecimal(dataValue(span, "rows.hours"))).isEqualByComparingTo("15");
        assertThat(number(span, "rows.restDays")).isEqualTo(2);
        String noTime = getAs(a.session(), "/api/attendance/self/leave-estimate?start=2026-08-03&end=2026-08-03");
        assertThat(new BigDecimal(dataValue(noTime, "rows.hours"))).isEqualByComparingTo("7.5");
    }
}
