package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.common.base.handler.OaJsonb;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.util.List;

/**
 * 离职审批联动 + 登录账号停启 (2026-11-04 联动刀): 审批中心独立发起 = 通过自动建待确认
 * 离职单 (员工置 3); 人事侧发起 = 幂等锚命中不重建; 日巡到点转 4 已离职 + 停登录账号
 * (sys_user status=1, 重登被拒); 日巡前撤销 = 回在职 + 账号恢复幂等。离职链走 V216 种子。
 */
class PersonnelResignAccountLinkFlowTest extends PersonnelApprovalTestSupport {

    private static final String BRIDGE_USER = "personnel_link_bridge";
    private static final String BRIDGE_NAME = "联动测试桥接账号";
    private static final String BRIDGE_PASSWORD = "PersonnelLink123";

    @Test
    @DisplayName("LV-R01 离职审批通过 = 自动建待确认离职单 + 员工置 3; 日巡到点转 4 + 停账号拒登录")
    void resignApprovalCreatesSlipSweepDisablesAccount() {
        long userId = ensureUser(BRIDGE_USER, BRIDGE_NAME, BRIDGE_PASSWORD);
        long emp = onboard("FLOW-RESIGN-01", "离职联动员工", 0, LocalDate.of(2026, 1, 1));
        bindAccount(emp, userId);
        // 刀⑤ D28: 离职必须本人发起 —— 以桥接账号会话提交 (离职员工由服务器写成本人)
        String selfSession = loginSession(BRIDGE_USER, BRIDGE_PASSWORD);
        long formId = applyCenterAsSelf(selfSession,
                Map.of("leaveReasonDesc", "个人原因", "remark", "交接完成"), "2026-11-02");
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
        assertThat(workStatusOf(emp)).isEqualTo(3);
        long slip = jdbc.queryForObject(
                "select id from hros_employee_leave where approval_form_id = ?", Long.class, formId);
        assertThat(jdbc.queryForObject(
                "select confirm_status from hros_employee_leave where id = ?",
                Integer.class, slip)).isEqualTo(0);
        lifecycle.sweepLeaveDates();
        assertThat(workStatusOf(emp)).isEqualTo(4);
        assertThat(accountStatus(userId)).isEqualTo(1);
        assertThat(code(post("/api/auth/login",
                Map.of("username", BRIDGE_USER, "password", BRIDGE_PASSWORD)))).isNotEqualTo("OK");
    }

    @Test
    @DisplayName("LV-R02 人事侧发起离职挂审批: 通过不重建设单 (幂等锚); 日巡转终态停账号")
    void resignPersonnelSideIdempotent() {
        long userId = ensureUser(BRIDGE_USER, BRIDGE_NAME, BRIDGE_PASSWORD);
        long emp = onboard("FLOW-RESIGN-02", "离职幂等员工", 0, LocalDate.of(2026, 1, 1));
        bindAccount(emp, userId);
        assertOk(post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(emp), "leaveType", 4, "leaveReason", 19,
                "leaveDate", "2026-11-02", "submitApproval", true,
                "approverUserIds", List.of(String.valueOf(seedApproverId())))));
        assertThat(workStatusOf(emp)).isEqualTo(3);
        long formId = jdbc.queryForObject(
                "select approval_form_id from hros_employee_leave "
                        + "where employee_id = ? and confirm_status = 0", Long.class, emp);
        approveToEnd(formId);
        assertThat(jdbc.queryForObject(
                "select count(*) from hros_employee_leave where employee_id = ?",
                Integer.class, emp)).isEqualTo(1);
        lifecycle.sweepLeaveDates();
        assertThat(workStatusOf(emp)).isEqualTo(4);
        assertThat(accountStatus(userId)).isEqualTo(1);
    }

    @Test
    @DisplayName("LV-R03 日巡前撤销离职 = 回在职 + 单据已撤销 + 账号恢复幂等 (未被误停)")
    void resignRevokeBeforeSweep() {
        long userId = ensureUser(BRIDGE_USER, BRIDGE_NAME, BRIDGE_PASSWORD);
        long emp = onboard("FLOW-RESIGN-03", "离职撤销员工", 0, LocalDate.of(2026, 1, 1));
        bindAccount(emp, userId);
        assertOk(post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(emp), "leaveType", 4, "leaveReason", 19,
                "leaveDate", "2026-11-10")));
        assertThat(workStatusOf(emp)).isEqualTo(3);
        assertOk(post("/api/personnel/leave/revoke", Map.of(
                "id", String.valueOf(emp), "workStatus", 2)));
        assertThat(workStatusOf(emp)).isEqualTo(2);
        assertThat(accountStatus(userId)).isEqualTo(0);
        assertThat(lifecycle.sweepLeaveDates()).isZero();
    }

    // ==== helpers ====

    /** 指定会话在审批中心发起离职 (刀⑤ 本人发起; ext 只带说明/备注, 员工由服务器写成本人) */
    private long applyCenterAsSelf(String session, Map<String, Object> ext, String startDate) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", 3);
        body.put("reason", "离职联动集成测试");
        body.put("startDate", startDate);
        body.put("approverUserIds", List.of(String.valueOf(seedApproverId())));
        body.put("ext", OaJsonb.write(ext));
        String resp = postAs(session, "/api/approval/form/apply", body);
        assertOk(resp);
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    private void bindAccount(long emp, long userId) {
        // 同名桥接账号跨用例复用, 前序用例可能停用过: 绑定前复位启用 (停用账号绑定闸 PER-1113)
        jdbc.update("update sys_user set status = 0 where id = ?", userId);
        assertOk(post("/api/personnel/employee/account/bind",
                Map.of("employeeId", String.valueOf(emp), "userId", String.valueOf(userId))));
    }

    private int accountStatus(long userId) {
        return jdbc.queryForObject("select status from sys_user where id = ?",
                Integer.class, userId);
    }
}
