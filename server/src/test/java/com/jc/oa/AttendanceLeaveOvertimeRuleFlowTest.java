package com.jc.oa;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 工资考勤全链刀② 验收 · 请假规则与加班调休 (B2/B3/G9/C1–C5): 11-01 验收用例 LV01/02/05–08/11/12、
 * OT01–OT08 转绿。标准班 (09:00–18:00 午休 90 分钟 = 450 min/天), 事假/调休 min_minutes 默认 30。
 */
class AttendanceLeaveOvertimeRuleFlowTest extends AttendanceTestSupport {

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

    /** 发起请假 (可带 ext.hours); 返回响应文本 */
    private String applyLeave(Who who, int leaveType, String from, String to, String hours) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", 9);
        body.put("reason", "考勤集成测试");
        body.put("leaveType", leaveType);
        body.put("startDate", from);
        body.put("endDate", to);
        if (hours != null) {
            body.put("ext", "{\"hours\":" + hours + "}");
        }
        body.put("approverUserIds", List.of(String.valueOf(approverUserId)));
        return postAs(who.session(), "/api/approval/form/apply", body);
    }

    private void applyApproved(Who who, int leaveType, String from, String to) {
        long form = Long.parseLong(dataValue(applyLeave(who, leaveType, from, to, null), "form.id"));
        assertOk(approve(approverSession, form));
        // 配给刀 V210 请假流程种子: >3 天单 defaultNodes 总经办 (seed_apr01~03 依次); ≤3 天单已终审跳过
        if (formStatus(form) == 1) {
            for (String name : List.of("seed_apr01", "seed_apr02", "seed_apr03")) {
                var login = rest.postForEntity("/api/auth/login",
                        Map.of("username", name, "password", "Approve2026"), String.class);
                approve(login.getHeaders().getFirst("Set-Cookie"), form);
            }
        }
    }

    private void grant(long emp, int leaveType, int days) {
        assertOk(post("/api/attendance/leave-balance/save",
                Map.of("employeeId", String.valueOf(emp), "leaveType", leaveType, "year", "2026",
                        "grantedDays", days)));
    }

    private void grantComp(long emp, int days) {
        // 配给刀②起调整原因必填 (DTO @NotBlank, 服务端能力同刀)
        assertOk(post("/api/attendance/leave-balance/adjust", Map.of("employeeId", String.valueOf(emp),
                "leaveType", 6, "statYear", 2026, "action", 1, "days", days, "remark", "测试折入调休")));
    }

    /** 发起加班单 (带时刻 + 指派审批人); 返回响应文本 */
    private String applyOvertime(Who who, String date, String start, String end) {
        Map<String, Object> body = new HashMap<>(overtimeAt(date, start, end));
        body.put("approverUserIds", List.of(String.valueOf(approverUserId)));
        return postAs(who.session(), "/api/approval/form/apply", body);
    }

    private BigDecimal remainingDays(long emp, int type) {
        return rows(get("/api/attendance/leave-balances?year=2026&employeeId=" + emp)).stream()
                .filter(r -> ((Number) r.get("leaveType")).intValue() == type)
                .map(r -> new BigDecimal(String.valueOf(r.get("remainingDays")))).findFirst().orElseThrow();
    }

    // ------------------------------------------------------------ 请假 (G9/B2/B3)

    @Test
    @DisplayName("LV01 标准班请年假 1 天 → 余额扣 1 天 (班次 7.5h 不按 8 小时折)")
    void annualLeaveDeductsOneDay() {
        Who a = applicant(fixedGroup());
        grant(a.emp(), 5, 5);
        applyApproved(a, 5, "2026-08-05", "2026-08-05");
        assertThat(remainingDays(a.emp(), 5)).isEqualByComparingTo("4");
    }

    @Test
    @DisplayName("LV02 年假余额不足 (余 1 请 2 工作日) → 提交即拒 APR-1105 (D2 不透支)")
    void annualLeaveOverdraftRejectedAtSubmit() {
        Who a = applicant(fixedGroup());
        grant(a.emp(), 5, 1);
        assertThat(code(applyLeave(a, 5, "2026-08-05", "2026-08-06", null))).isEqualTo("APR-1105");
    }

    @Test
    @DisplayName("LV05 事假按小时请 (ext.hours 2) → 时长 2 小时 (B2/D1)")
    void personalLeaveByHours() {
        Who a = applicant(fixedGroup());
        String resp = applyLeave(a, 1, "2026-08-05", "2026-08-05", "2");
        assertOk(resp);
        assertThat(new BigDecimal(dataValue(resp, "form.durationHours"))).isEqualByComparingTo("2");
    }

    @Test
    @DisplayName("B2 假种粒度: 事假 0.4 小时 (24 分钟, 非 30 分钟整数倍) → 提交即拒 APR-1104")
    void granularityRejected() {
        Who a = applicant(fixedGroup());
        assertThat(code(applyLeave(a, 1, "2026-08-05", "2026-08-05", "0.4"))).isEqualTo("APR-1104");
    }

    @Test
    @DisplayName("LV06 有调休余额时请事假 → 提交成功且响应带「先用调休」提示, 余额不自动扣 (C9)")
    void personalLeaveHintsCompensatory() {
        Who a = applicant(fixedGroup());
        grantComp(a.emp(), 1);
        String resp = applyLeave(a, 1, "2026-08-05", "2026-08-05", "2");
        assertOk(resp);
        assertThat(resp).contains("调休");
        assertThat(compMinutes(a.emp())).isEqualTo(450);
    }

    @Test
    @DisplayName("B2·小时制: 事假未带 ext.hours (半天档旁路) → 提交即拒 APR-1124")
    void personalLeaveRequiresHours() {
        Who a = applicant(fixedGroup());
        assertThat(code(applyLeave(a, 1, "2026-08-05", "2026-08-05", null))).isEqualTo("APR-1124");
    }

    @Test
    @DisplayName("B2·小时制: 事假小时数超范围容量 (单日 99 小时) → 提交即拒 APR-1125")
    void personalLeaveHoursOverCapacity() {
        Who a = applicant(fixedGroup());
        assertThat(code(applyLeave(a, 1, "2026-08-05", "2026-08-05", "99"))).isEqualTo("APR-1125");
    }

    @Test
    @DisplayName("B2·小时制: 事假按小时跨天 (3 天 16 小时) → 时长 16 小时 (ext.hours 放开跨天)")
    void personalLeaveHoursCrossDay() {
        Who a = applicant(fixedGroup());
        String resp = applyLeave(a, 1, "2026-08-05", "2026-08-07", "16");
        assertOk(resp);
        assertThat(new BigDecimal(dataValue(resp, "form.durationHours"))).isEqualByComparingTo("16");
    }

    @Test
    @DisplayName("LV07 调休按半小时请 (ext.hours 0.5, min_minutes 30) → 可提交, 时长 0.5 小时; 通过后扣 30 分钟")
    void compensatoryByHalfHour() {
        Who a = applicant(fixedGroup());
        grantComp(a.emp(), 1);
        String resp = applyLeave(a, 6, "2026-08-05", "2026-08-05", "0.5");
        assertOk(resp);
        assertThat(new BigDecimal(dataValue(resp, "form.durationHours"))).isEqualByComparingTo("0.5");
        assertOk(approve(approverSession, Long.parseLong(dataValue(resp, "form.id"))));
        assertThat(compMinutes(a.emp())).isEqualTo(420);
    }

    @Test
    @DisplayName("LV08 调休余额 0 仍请调休 → 提交即拒 APR-1105 (C8 不透支)")
    void compensatoryOverdraftRejected() {
        Who a = applicant(fixedGroup());
        assertThat(code(applyLeave(a, 6, "2026-08-05", "2026-08-05", "0.5"))).isEqualTo("APR-1105");
    }

    @Test
    @DisplayName("LV11 周五至下周一请年假 → 只扣 2 个工作日 (发 5 剩 3), 周六无日结行 (V222 摘回写自动重算, 经手动重算生效)")
    void leaveSkipsWeekend() {
        Who a = applicant(fixedGroup());
        grant(a.emp(), 5, 5);
        applyApproved(a, 5, "2026-08-07", "2026-08-10");
        assertThat(remainingDays(a.emp(), 5)).isEqualByComparingTo("3");
        assertOk(recalc(a.emp(), "2026-08-07", "2026-08-10"));
        assertThat(statusOn(a.emp(), "2026-08-08")).isNull();
        assertThat(statusOn(a.emp(), "2026-08-07")).isEqualTo(6);
    }

    @Test
    @DisplayName("LV12 排班员工按当天班次折算: 早班 (8h=480min) 请 1 天 → 日结 shift/leave 480 min, 扣 1 天 (A2; V222 经手动重算)")
    void scheduledLeaveUsesDayShiftMinutes() {
        long early = shift(Map.of("workStart", "08:00", "workEnd", "17:00", "restStart", "12:00",
                "restEnd", "13:00", "graceMinutes", 0));
        Who a = applicant(group(early, 2, MON_TO_FRI));
        grant(a.emp(), 5, 5);
        assertOk(post("/api/attendance/schedule/set", Map.of("employeeId", String.valueOf(a.emp()),
                "startDate", "2026-08-05", "shiftId", String.valueOf(early))));
        applyApproved(a, 5, "2026-08-05", "2026-08-05");
        assertThat(remainingDays(a.emp(), 5)).isEqualByComparingTo("4");
        assertOk(recalc(a.emp(), "2026-08-05", "2026-08-05"));
        assertThat(num(daily(a.emp(), "2026-08-05"), "shiftMinutes")).isEqualTo(480);
        assertThat(num(daily(a.emp(), "2026-08-05"), "leaveMinutes")).isEqualTo(480);
    }

    // ------------------------------------------------------------ 加班与调休 (C1–C5)

    /** 提前一天提交 → 拨钟到加班次日补卡 → 审批 → 返回该单入账分钟 */
    private int overtimeFlow(Who who, String date, String start, String end, String in, String out) {
        LocalDate d = LocalDate.parse(date);
        pin(d.minusDays(1) + " 10:00:00");
        long form = Long.parseLong(dataValue(applyOvertime(who, date, start, end), "form.id"));
        pin(d.plusDays(1) + " 09:00:00");
        if (in != null) {
            day(who.emp(), date, in, out);
        }
        assertOk(approve(approverSession, form));
        Integer minutes = jdbc.queryForObject(
                "select coalesce(sum(minutes), 0) from hros_leave_balance_log where change_type = 5 and source_form_id = ?",
                Integer.class, form);
        return minutes == null ? 0 : minutes;
    }

    @Test
    @DisplayName("OT01 加班开始时刻在未来时提交 → 成功, 单据带开始/结束时刻 (C1); 同日直差分钟落 ext")
    void overtimeFormCarriesTimes() {
        Who a = applicant(fixedGroup());
        pin("2026-08-03 10:00:00");
        String resp = applyOvertime(a, "2026-08-04", "18:00", "20:00");
        assertOk(resp);
        assertThat(dataValue(resp, "form.startTime")).isEqualTo("18:00");
        assertThat(dataValue(resp, "form.endTime")).isEqualTo("20:00");
        assertThat(jdbc.queryForObject("select ext ->> 'durationMinutes' from hros_approval_form where id = ?",
                String.class, Long.parseLong(dataValue(resp, "form.id")))).isEqualTo("120");
    }

    @Test
    @DisplayName("OT02 加班开始时刻已过才提交 → 拒 APR-1106 (C1 已开始不得补申请); 跨天单拒 APR-1108")
    void overtimeNotAdvanceRejected() {
        Who a = applicant(fixedGroup());
        pin("2026-08-04 19:00:00");
        assertThat(code(applyOvertime(a, "2026-08-04", "18:00", "20:00"))).isEqualTo("APR-1106");
        assertThat(code(postAs(a.session(), "/api/approval/form/apply", Map.of("formType", 12, "reason", "跨天",
                "startDate", "2026-08-05", "endDate", "2026-08-06",
                "approverUserIds", List.of(String.valueOf(approverUserId)))))).isEqualTo("APR-1108");
    }

    @Test
    @DisplayName("OT09 加班时刻倒挂 (21:00~18:00) → 拒 APR-1107 (计划 3.1 #6; 既有时刻闸零改动重钉)")
    void overtimeTimeInvalidRejected() {
        Who a = applicant(fixedGroup());
        pin("2026-08-03 10:00:00");
        assertThat(code(applyOvertime(a, "2026-08-04", "21:00", "18:00"))).isEqualTo("APR-1107");
        assertThat(dataValue(applyOvertime(a, "2026-08-04", "18:00", "21:00"), "form.startTime"))
                .as("同日 18:00~21:00 照旧可提交 (3.0 小时为前端只读试算)")
                .isEqualTo("18:00");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "OT03 工作日 18:00 起·20:30 下班 → 150 | 2026-08-04 | 09:00 | 20:30 | 18:00 | 21:00 | 150",
        "OT04 申请 18:00–20:00·21:00 下班 → 120 (超出申请结束不算) | 2026-08-05 | 09:00 | 21:00 | 18:00 | 20:00 | 120",
        "OT05 申请 19:00–21:00·18:30 下班 → 0 (下班卡早于申请开始) | 2026-08-06 | 09:00 | 18:30 | 19:00 | 21:00 | 0",
        "OT06 周六申请 09:00–18:00·实打 10:00–16:00 → 270 (申请 ∩ 卡 − 午休) | 2026-08-08 | 10:00 | 16:00 | 09:00 | 18:00 | 270",
        "OT07 1:1 按分钟折调休 (18:00–20:00·20:00 下班) → 120 | 2026-08-11 | 09:00 | 20:00 | 18:00 | 20:00 | 120"})
    void overtimeByPunch(String name, String date, String in, String out, String start, String end, int expected) {
        Who a = applicant(fixedGroup());
        assertThat(overtimeFlow(a, date, start, end, in, out)).as(name).isEqualTo(expected);
        assertThat(compMinutes(a.emp())).as(name).isEqualTo(expected);
    }

    @Test
    @DisplayName("OT08 审批通过但当天下班卡还没有 → 暂不入账 (C2)")
    void noOffCardNoCredit() {
        Who a = applicant(fixedGroup());
        assertThat(overtimeFlow(a, "2026-08-04", "18:00", "20:00", "09:00", null)).isEqualTo(0);
        assertThat(creditedMinutes(a.emp())).isEmpty();
    }
}
