package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 打卡模拟链路集成测试 (V218 刀): 预演不落库同源评估 / 真打 source=7 + 当日日结重算 /
 * 请假覆盖出整天/半天 (离岗返岗) 口径 / 清理逻辑删 + 重算恢复 / 全库清理确认闸。
 * 请假走真实审批链 (部门负责人路由, 链路同 AttendanceApprovalLinkFlowTest)。
 * 验收口径见 docs/归档/任务计划-打卡模拟-2026-11-05.md。
 */
class AttendanceSimulateFlowTest extends AttendanceTestSupport {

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

    private String dryRun(long emp, int punchType, String at) {
        return post("/api/attendance/simulate/dry-run",
                Map.of("employeeId", String.valueOf(emp), "punchType", punchType, "punchedAt", at));
    }

    private String simPunch(long emp, int punchType, String at) {
        return post("/api/attendance/simulate/punch",
                Map.of("employeeId", String.valueOf(emp), "punchType", punchType, "punchedAt", at));
    }

    private Object at(String resp, String path) {
        return JsonPath.parse(resp).read("$.data." + path, Object.class);
    }

    private boolean boolAt(String resp, String path) {
        return Boolean.TRUE.equals(at(resp, path));
    }

    private void grant(long emp, int days) {
        assertOk(post("/api/attendance/leave-balance/save", Map.of("employeeId", String.valueOf(emp),
                "leaveType", 5, "year", "2026", "grantedDays", days)));
    }

    /** 员工入审批部门并出会话 (请假走部门负责人路由的前置) */
    private long deptEmployee() {
        long emp = employee(fixedGroup());
        moveTo(emp, deptId);
        return emp;
    }

    private long approvedLeave(long emp, String from, String to, Integer startSlot, Integer endSlot) {
        Map<String, Object> form = new HashMap<>(Map.of("formType", 9, "leaveType", 5,
                "startDate", from, "endDate", to));
        if (startSlot != null) {
            form.put("startSlot", startSlot);
            form.put("endSlot", endSlot);
        }
        long formId = apply(account(emp), form, approverUserId);
        assertOk(approve(approverSession, formId));
        return formId;
    }

    @Test
    @DisplayName("SIM-01 预演: 已有下班卡时预演迟到上班卡判 2 迟到 30 分钟, 候选卡不落库")
    void dryRunLateWithoutPersist() {
        long emp = employee(fixedGroup());
        punch(emp, 2, "2026-07-06 18:01:00"); // 管理端补录下班卡作底, 单卡日预演会判缺卡
        String dry = dryRun(emp, 1, "2026-07-06 09:30:00");
        assertOk(dry);
        assertThat(number(dry, "statusCode")).isEqualTo(2);
        assertThat(number(dry, "lateMinutes")).isEqualTo(30);
        assertThat(boolAt(dry, "noGroup")).isFalse();
        assertThat(boolAt(dry, "noShift")).isFalse();
        assertThat(rows(get("/api/attendance/punches?size=50&employeeId=" + emp))).hasSize(1);
    }

    @Test
    @DisplayName("SIM-02 真打: source=7 落流水 + 当日日结重算 (单上班卡先判缺卡, 补齐下班卡翻迟到); 同刻重复拒 ATT-1020")
    void simPunchLateAndDuplicate() {
        long emp = employee(fixedGroup());
        String resp = simPunch(emp, 1, "2026-07-06 09:30:00");
        assertOk(resp);
        assertThat(number(resp, "punch.source")).isEqualTo(7);
        assertThat(number(resp, "daily.status")).isEqualTo(4); // 状态优先级: 缺卡 > 迟到
        assertThat(code(simPunch(emp, 1, "2026-07-06 09:30:00"))).isEqualTo("ATT-1020");
        String off = simPunch(emp, 2, "2026-07-06 18:01:00");
        assertOk(off);
        assertThat(number(off, "daily.status")).isEqualTo(2);
        assertThat(number(off, "daily.lateMinutes")).isEqualTo(30);
        assertThat(statusOn(emp, "2026-07-06")).isEqualTo(2);
    }

    @Test
    @DisplayName("SIM-03 整天假 (真实审批链通过) 覆盖: 预演判 6 请假, portion=1 整天")
    void fullDayLeaveCovering() {
        long emp = deptEmployee();
        grant(emp, 3);
        approvedLeave(emp, "2026-07-07", "2026-07-07", null, null);
        String dry = dryRun(emp, 1, "2026-07-07 09:30:00");
        assertOk(dry);
        assertThat(number(dry, "statusCode")).isEqualTo(6);
        assertThat(boolAt(dry, "leaveCovering")).isTrue();
        assertThat(number(dry, "leavePortion")).isEqualTo(1);
    }

    @Test
    @DisplayName("SIM-04 半天假 (上午假) 另半天按卡判 (V222 G3): 卡不齐判缺卡 (portion=2), 打齐判正常")
    void halfDayLeavePortion() {
        long emp = deptEmployee();
        grant(emp, 3);
        approvedLeave(emp, "2026-07-08", "2026-07-08", 1, 1);
        // 只打返岗上班卡 (下午段时刻) 无下班卡 → 缺卡 (半天假批着, 不判旷工也不判 6)
        String onDry = dryRun(emp, 1, "2026-07-08 13:30:00");
        assertOk(onDry);
        assertThat(number(onDry, "statusCode")).isEqualTo(4);
        assertThat(number(onDry, "leavePortion")).isEqualTo(2);
        // 只打下班卡缺上班卡 → 同判缺卡
        String offDry = dryRun(emp, 2, "2026-07-08 18:01:00");
        assertOk(offDry);
        assertThat(number(offDry, "statusCode")).isEqualTo(4);
        assertThat(number(offDry, "leavePortion")).isEqualTo(2);
        // 真打齐上下班卡 → 按卡判正常 (半天假行不再整日 6, 另半天出勤口径)
        assertOk(simPunch(emp, 1, "2026-07-08 13:30:00"));
        assertOk(simPunch(emp, 2, "2026-07-08 18:01:00"));
        assertThat(statusOn(emp, "2026-07-08")).isEqualTo(1);
    }

    @Test
    @DisplayName("SIM-05 清理: 逻辑删 source=7 + 重算恢复旷工; 全库清理须显式确认 ATT-1092")
    void cleanupRestoresAndConfirmGate() {
        long emp = employee(fixedGroup());
        assertOk(simPunch(emp, 1, "2026-07-06 09:30:00"));
        assertThat(statusOn(emp, "2026-07-06")).isEqualTo(4); // 单上班卡 = 缺卡 (状态优先级: 缺卡 > 迟到)
        assertThat(code(post("/api/attendance/simulate/cleanup", Map.of()))).isEqualTo("ATT-1092");
        String cleaned = post("/api/attendance/simulate/cleanup",
                Map.of("employeeId", String.valueOf(emp)));
        assertOk(cleaned);
        assertThat(number(cleaned, "punchCount")).isEqualTo(1);
        assertThat(number(cleaned, "employeeCount")).isEqualTo(1);
        assertThat(rows(get("/api/attendance/punches?size=50&employeeId=" + emp))).isEmpty();
        assertThat(statusOn(emp, "2026-07-06")).isEqualTo(5);
        String allClear = post("/api/attendance/simulate/cleanup", Map.of("confirmAll", true));
        assertOk(allClear); // 全库通道走通即可 —— 同 JVM 一库类间共享, 跨用例残留卡数不定不钉计数
    }

    @Test
    @DisplayName("SIM-06 无锚预演: 未挂组出 noGroup, 休息日出 noShift, 状态列折空")
    void dryRunWithoutAnchor() {
        long noGroupEmp = employee(null);
        String noGroup = dryRun(noGroupEmp, 1, "2026-07-06 09:30:00");
        assertOk(noGroup);
        assertThat(boolAt(noGroup, "noGroup")).isTrue();
        assertThat(at(noGroup, "statusCode")).isNull();
        long emp = employee(fixedGroup());
        String restDay = dryRun(emp, 1, "2026-07-05 09:30:00");
        assertOk(restDay);
        assertThat(boolAt(restDay, "noShift")).isTrue();
        assertThat(at(restDay, "statusCode")).isNull();
    }
}
