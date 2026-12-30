package com.jc.oa;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 审批时间三段式刀③ 切片2 请假验收集 (自 AttendanceLeaveOvertimeRuleFlowTest 拆出控文件长):
 * 服务端自算分钟落 ext.durationMinutes / 按天假种同日落 durationDays / 按小时档与 ext.hours
 * 不一致拒 (APR-1139); 标准班 (09:00–18:00 午休 90 分钟 = 450 min/天)。
 */
class AttendanceLeaveMinutesFlowTest extends AttendanceTestSupport {

    private static final String DURATION_MINUTES_SQL =
            "select ext ->> 'durationMinutes' from hros_approval_form where id = ?";
    private static final String DURATION_DAYS_SQL =
            "select ext ->> 'durationDays' from hros_approval_form where id = ?";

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

    private record Who(long emp, String session) {
    }

    private Who applicant(long groupId) {
        long emp = employee(groupId);
        moveTo(emp, deptId);
        return new Who(emp, account(emp));
    }

    private void grant(long emp, int leaveType, int days) {
        assertOk(post("/api/attendance/leave-balance/save",
                Map.of("employeeId", String.valueOf(emp), "leaveType", leaveType, "year", "2026",
                        "grantedDays", days)));
    }

    /** 切片2: 假种单位改「小时」(测试库 Flyway 默认全为天; 真实库由假种设置配置) */
    private void setPersonalHourUnit(boolean hourUnit) {
        jdbc.update("update hros_leave_type set unit = ? where code = 1", hourUnit ? 2 : 1);
    }

    @Test
    @DisplayName("切片2 T8 年假 11-27 上午→下午 → 1 天: ext.durationDays=1 / durationMinutes=450, duration_hours=7.5")
    void annualHalfDayStoresMinutesAndDays() {
        Who a = applicant(fixedGroup());
        grant(a.emp(), 5, 5);
        Map<String, Object> body = new HashMap<>();
        body.put("formType", 9);
        body.put("reason", "切片2 T8 半天年假");
        body.put("leaveType", 5);
        body.put("startDate", "2026-11-27");
        body.put("endDate", "2026-11-27");
        body.put("startSlot", 1);
        body.put("endSlot", 2);
        body.put("approverUserIds", List.of(String.valueOf(approverUserId)));
        String resp = postAs(a.session(), "/api/approval/form/apply", body);
        assertOk(resp);
        long formId = Long.parseLong(dataValue(resp, "form.id"));
        assertThat(jdbc.queryForObject(DURATION_MINUTES_SQL, String.class, formId)).isEqualTo("450");
        assertThat(jdbc.queryForObject(DURATION_DAYS_SQL, String.class, formId)).isEqualTo("1");
        assertThat(new BigDecimal(dataValue(resp, "form.durationHours"))).isEqualByComparingTo("7.5");
    }

    @Test
    @DisplayName("切片2 事假按小时 09:00~11:00 (hours 2) → ext.durationMinutes=120, 不写 durationDays")
    void personalLeaveStoresServerMinutes() {
        Who a = applicant(fixedGroup());
        setPersonalHourUnit(true);
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("formType", 9);
            body.put("reason", "切片2 小时直减");
            body.put("leaveType", 1);
            body.put("startDate", "2026-08-05");
            body.put("endDate", "2026-08-05");
            body.put("ext", "{\"hours\":2,\"startTime\":\"09:00\",\"endTime\":\"11:00\"}");
            body.put("approverUserIds", List.of(String.valueOf(approverUserId)));
            String resp = postAs(a.session(), "/api/approval/form/apply", body);
            assertOk(resp);
            long formId = Long.parseLong(dataValue(resp, "form.id"));
            assertThat(jdbc.queryForObject(DURATION_MINUTES_SQL, String.class, formId)).isEqualTo("120");
            assertThat(jdbc.queryForObject(DURATION_DAYS_SQL, String.class, formId)).isNull();
            assertThat(new BigDecimal(dataValue(resp, "form.durationHours"))).isEqualByComparingTo("2");
        } finally {
            setPersonalHourUnit(false);
        }
    }

    @Test
    @DisplayName("切片2 T10 事假 ext.hours=1 而 09:00~12:00 自算 3 小时 → 提交即拒 APR-1139")
    void leaveHoursMismatchRejected() {
        Who a = applicant(fixedGroup());
        setPersonalHourUnit(true);
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("formType", 9);
            body.put("reason", "切片2 前端小时与自算不一致");
            body.put("leaveType", 1);
            body.put("startDate", "2026-08-05");
            body.put("endDate", "2026-08-05");
            body.put("ext", "{\"hours\":1,\"startTime\":\"09:00\",\"endTime\":\"12:00\"}");
            body.put("approverUserIds", List.of(String.valueOf(approverUserId)));
            assertThat(code(postAs(a.session(), "/api/approval/form/apply", body)))
                    .isEqualTo("APR-1139");
        } finally {
            setPersonalHourUnit(false);
        }
    }

    @Test
    @DisplayName("精算刀 2026-12-07 整天事假 09:00~18:00 hours=7.5 (窗口工时=班次全天) → OK, durationMinutes=450")
    void fullDayPersonalLeaveWindowHoursAccepted() {
        Who a = applicant(fixedGroup());
        setPersonalHourUnit(true);
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("formType", 9);
            body.put("reason", "精算刀整天事假窗口工时");
            body.put("leaveType", 1);
            body.put("startDate", "2026-08-05");
            body.put("endDate", "2026-08-05");
            body.put("ext", "{\"hours\":7.5,\"startTime\":\"09:00\",\"endTime\":\"18:00\"}");
            body.put("approverUserIds", List.of(String.valueOf(approverUserId)));
            String resp = postAs(a.session(), "/api/approval/form/apply", body);
            assertOk(resp);
            long formId = Long.parseLong(dataValue(resp, "form.id"));
            assertThat(jdbc.queryForObject(DURATION_MINUTES_SQL, String.class, formId)).isEqualTo("450");
        } finally {
            setPersonalHourUnit(false);
        }
    }

    @Test
    @DisplayName("精算刀 2026-12-07 整天事假交直减 9h → 拒 APR-1139 (自算窗口 7.5, 午休不计假)")
    void fullDayDirectDiffHoursRejected() {
        Who a = applicant(fixedGroup());
        setPersonalHourUnit(true);
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("formType", 9);
            body.put("reason", "精算刀直减小时拒");
            body.put("leaveType", 1);
            body.put("startDate", "2026-08-05");
            body.put("endDate", "2026-08-05");
            body.put("ext", "{\"hours\":9,\"startTime\":\"09:00\",\"endTime\":\"18:00\"}");
            body.put("approverUserIds", List.of(String.valueOf(approverUserId)));
            assertThat(code(postAs(a.session(), "/api/approval/form/apply", body)))
                    .isEqualTo("APR-1139");
        } finally {
            setPersonalHourUnit(false);
        }
    }
}