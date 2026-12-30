package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 考勤规则对齐后半 (打卡解禁线刀① G11/G12/G13/OT08):
 * ① G12 销假后日结自动恢复 (无手动重算); ② OT08 后补下班卡追溯入账;
 * ③ G11 按组补卡上限与可补天数窗口; ④ G13 固定班禁提调换班。
 * 口径单源 docs/任务计划-考勤规则对齐-2026-11-14.md §3.1 (AP07/OT08/AP03/AP04/AP10)。
 */
class AttendanceRulesAlignExtraFlowTest extends AttendanceTestSupport {

    private String leaveApproverSession;
    private long leaveApproverUserId;

    /** 审批链环境 (单日假 ≤3 天负责人终审), 返回被测员工 id */
    private long employeeWithApprover(long emp) {
        long approverEmp = employee(null);
        leaveApproverSession = account(approverEmp);
        leaveApproverUserId = userIdOf(approverEmp);
        moveTo(emp, deptLedBy(approverEmp));
        return emp;
    }

    @Test
    @DisplayName("G12/AP07 销假通过后日结自动恢复 (不手动重算)")
    void cancelLeaveRestoresDailyAutomatically() {
        long emp = employeeWithApprover(employee(fixedGroup()));
        String empSession = account(emp);
        assertOk(post("/api/attendance/leave-balance/save", Map.of("employeeId", String.valueOf(emp),
                "leaveType", 5, "year", "2026", "grantedDays", 3)));
        Map<String, Object> leave = new HashMap<>(Map.of("formType", 9, "leaveType", 5,
                "startDate", "2026-08-05", "endDate", "2026-08-05"));
        long leaveId = apply(empSession, leave, leaveApproverUserId);
        assertOk(approve(leaveApproverSession, leaveId));
        // 请假回写只扣账不重算 (V222 起), 先手动重算建出日结行, 再验销假是否自动恢复
        assertOk(recalc(emp, "2026-08-05", "2026-08-05"));
        assertThat(statusOn(emp, "2026-08-05")).as("请假日在结").isEqualTo(6);
        // 销假 (formType=32 + ext.originFormId): 通过即自动恢复, 不再手动 recalc
        Map<String, Object> cancel = new HashMap<>(Map.of("formType", 32,
                "startDate", "2026-08-05", "endDate", "2026-08-05",
                "ext", "{\"originFormId\":" + leaveId + "}"));
    long cancelId = apply(empSession, cancel, leaveApproverUserId);
    assertOk(approve(leaveApproverSession, cancelId));
    assertThat(statusOn(emp, "2026-08-05")).as("销假后自动恢复(无卡=旷工)").isEqualTo(5);
    // 归属列清空 (updateStrategy=ALWAYS 修复点: 默认 NOT_NULL 会跳过 null 残留旧假, dayMark 仍按请假现算)
    Map<String, Object> restored = daily(emp, "2026-08-05");
    assertThat(restored.get("leaveFormId")).as("销假后冲抵单 id 清空").isNull();
    assertThat(restored.get("leaveType")).as("销假后假种快照清空").isNull();
  }

    @Test
    @DisplayName("OT08 审批时无下班卡不入账; 后补下班卡重算即追溯入账")
    void overtimeCreditedRetroactivelyAfterOffCard() {
        long approverEmp = employee(null);
        String approverSession = account(approverEmp);
        long approverUserId = userIdOf(approverEmp);
        long emp = employee(fixedGroup());
        // 只在未来日期批加班 (无下班卡)
        pin("2026-08-04 09:00:00");
        Map<String, Object> form = new HashMap<>(Map.of("formType", 12,
                "startDate", "2026-08-04", "endDate", "2026-08-04"));
        form.put("ext", "{\"startTime\":\"18:00\",\"endTime\":\"20:00\"}");
        long formId = apply(account(emp), form, approverUserId);
        assertOk(approve(approverSession, formId));
        assertThat(creditedMinutes(emp)).as("无下班卡不入账").isEmpty();
        // 后补下班卡 20:00 → 重算日结 → 追溯入账 120 分钟
        day(emp, "2026-08-04", "09:00", "20:00");
        assertOk(recalc(emp, "2026-08-04", "2026-08-04"));
        assertThat(creditedMinutes(emp)).as("追溯入账 120 分钟").containsExactly(120);
    }

    @Test
    @DisplayName("G11/AP03+AP04 考勤组可配补卡上限与可补天数 (回读生效)")
    void groupPatchCardConfigReadBack() {
        long shiftId = stdShift();
        String resp = post("/api/attendance/group/save", Map.of("name", uniq("ATT-GROUP"),
                "shiftId", String.valueOf(shiftId), "attendanceType", 1,
                "workdays", MON_TO_FRI, "enabled", true,
                "patchCardMonthlyLimit", 2, "patchCardDays", 7));
        assertOk(resp);
        long groupId = idIn(resp);
        Map<String, Object> body = JsonPath.parse(
                get("/api/attendance/group?id=" + groupId)).read("$.data.rows.group", Map.class);
        assertThat(num(body, "patchCardMonthlyLimit")).isEqualTo(2);
        assertThat(num(body, "patchCardDays")).isEqualTo(7);
    }

    @Test
    @DisplayName("G11 补卡配置为负值拒 ATT-1103")
    void groupPatchCardNegativeRejected() {
        long shiftId = stdShift();
        for (String[] bad : new String[][] {{"-1", "7"}, {"2", "-1"}}) {
            String resp = post("/api/attendance/group/save", Map.of("name", uniq("ATT-GROUP"),
                    "shiftId", String.valueOf(shiftId), "attendanceType", 1,
                    "workdays", MON_TO_FRI, "enabled", true,
                    "patchCardMonthlyLimit", Integer.parseInt(bad[0]),
                    "patchCardDays", Integer.parseInt(bad[1])));
            assertThat(code(resp)).as("负值拒").isEqualTo("ATT-1103");
        }
    }

    @Test
    @DisplayName("G13/AP10 固定班员工提调换班拒 APR-1130")
    void fixedGroupShiftExchangeRejected() {
        long emp = employee(fixedGroup());
        long late = shift(Map.of("workStart", "14:00", "workEnd", "22:00", "restStart", "17:00",
                "restEnd", "17:30", "graceMinutes", 0));
        long approverEmp = employee(null);
        account(approverEmp);
        long approverUserId = userIdOf(approverEmp);
        Map<String, Object> form = new HashMap<>(Map.of("formType", 30, "startDate", "2026-08-05"));
        form.put("ext", "{\"workDate\":\"2026-08-05\",\"targetShiftId\":" + late + "}");
        form.put("approverUserIds", List.of(String.valueOf(approverUserId)));
        form.put("reason", "考勤集成测试");
        String resp = postAs(account(emp), "/api/approval/form/apply", form);
        assertThat(code(resp)).as("固定班拒提调换班").isEqualTo("APR-1130");
    }

    @Test
    @DisplayName("调班断链修复: ext 缺项发起即拒 APR-1150 带字段名 (presence 闸在 Factory 先于 G13)")
    void shiftExchangeExtMissingRejected() {
        String session = account(employee(fixedGroup()));
        for (String[] c : new String[][] {
                {null, "workDate", "targetShiftId"},
                {"{\"workDate\":\"2026-08-05\"}", "targetShiftId", null},
                {"{\"targetShiftId\":\"1\"}", "workDate", null}}) {
            Map<String, Object> form = new HashMap<>(Map.of("formType", 30,
                    "startDate", "2026-08-05", "reason", "考勤集成测试"));
            if (c[0] != null) {
                form.put("ext", c[0]);
            }
            String resp = postAs(session, "/api/approval/form/apply", form);
            assertThat(code(resp)).as("缺项拒 " + c[0]).isEqualTo("APR-1150");
            String msg = JsonPath.parse(resp).read("$.message", String.class);
            assertThat(msg).contains(c[1]);
            if (c[2] != null) {
                assertThat(msg).contains(c[2]);
            }
        }
    }

    @Test
    @DisplayName("调班断链修复: workDate 不可判读拒 APR-1150 (排班制组, 可判读闸在 G13 后)")
    void shiftExchangeBadWorkDateRejected() {
        String session = account(employee(group(stdShift(), 2, MON_TO_FRI)));
        Map<String, Object> form = new HashMap<>(Map.of("formType", 30, "startDate", "2026-08-05",
                "reason", "考勤集成测试", "ext", "{\"workDate\":\"2026-13-99\",\"targetShiftId\":\"1\"}"));
        String resp = postAs(session, "/api/approval/form/apply", form);
        assertThat(code(resp)).isEqualTo("APR-1150");
        assertThat(JsonPath.parse(resp).read("$.message", String.class)).contains("workDate");
    }
}
