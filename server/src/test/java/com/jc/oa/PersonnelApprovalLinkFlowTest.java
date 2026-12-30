package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.util.List;

/**
 * 人事审批完结联动 (2026-11-04 联动刀, 翻 V143「纯展示不闸」): 录用/转正/异动三型
 * 审批通过 = 联动员工状态 (强一致, 业务闸拒 = 审批回滚) —— 录用→确认入职 / 转正→formalize
 * / 异动→confirm 生效 (主档+任职段); 驳回 = 状态零变化 (人事型 onRejected 默认空)。
 * 转正链走 V216 种子 (dept_leader + seed_apr01~03 两级复核); 离职+账号联动用例见
 * {@link PersonnelResignAccountLinkFlowTest}。
 */
class PersonnelApprovalLinkFlowTest extends PersonnelApprovalTestSupport {

    // ==== 录用 (1): 审批中心独立发起, ext.employeeId 联动确认入职 ====

    @Test
    @DisplayName("HR01 录用审批通过 = 确认入职: 待入职 -1 → 试用 1, 入职日随单")
    void hireApprovalAutoConfirmsEntry() {
        long emp = pendingIntent("FLOW-HIRE-01", "录用联动员工", 3);
        long formId = applyCenter(1, hireExt(emp), "2026-11-01");
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
        assertThat(workStatusOf(emp)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select hire_date::text from hros_employee where id = ?", String.class, emp))
                .isEqualTo("2026-11-01");
    }

    @Test
    @DisplayName("HR02 录用审批驳回 = 员工保持待入职")
    void hireRejectKeepsPending() {
        long emp = pendingIntent("FLOW-HIRE-02", "录用驳回员工", 0);
        long formId = applyCenter(1, hireExt(emp), "2026-11-01");
        rejectAtFirst(formId);
        assertThat(formStatus(formId)).isEqualTo(3);
        assertThat(workStatusOf(emp)).isEqualTo(-1);
    }

    @Test
    @DisplayName("HR03 录用单未带员工 (ext 缺 employeeId) = 通过但留痕跳过")
    void hireWithoutEmployeeSkips() {
        long formId = applyCenter(1, Map.of(), "2026-11-01");
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    // ==== 转正 (2): 人事侧 formal-apply 挂审批, 通过 = formalize 生效 ====

    @Test
    @DisplayName("FM01 转正审批通过 = 试用 1 → 正式 2 + formal_dt + 转正单就地升已确认")
    void formalApprovalAutoFormalizes() {
        long emp = onboard("FLOW-FORMAL-01", "转正联动员工", 3, LocalDate.of(2026, 8, 1));
        long formId = formalApply(emp, "2026-11-15");
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
        assertThat(workStatusOf(emp)).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "select formal_dt::text from hros_employee where id = ?", String.class, emp))
                .isEqualTo("2026-11-15");
        assertThat(jdbc.queryForObject(
                "select status from hros_emp_formal_task where approval_form_id = ?",
                Integer.class, formId)).isEqualTo(1);
    }

    @Test
    @DisplayName("FM02 转正审批驳回 = 员工保持试用, 转正单保持待确认")
    void formalRejectKeepsProbation() {
        long emp = onboard("FLOW-FORMAL-02", "转正驳回员工", 3, LocalDate.of(2026, 8, 1));
        long formId = formalApply(emp, "2026-11-15");
        rejectAtFirst(formId);
        assertThat(formStatus(formId)).isEqualTo(3);
        assertThat(workStatusOf(emp)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select status from hros_emp_formal_task where approval_form_id = ?",
                Integer.class, formId)).isEqualTo(0);
    }

    // ==== 异动 (4): 人事侧发起挂审批, 通过 = confirm 写主档生效 ====

    @Test
    @DisplayName("TR01 异动审批通过 = 部门/岗位写回主档 + 单据已生效 + 任职段开新段")
    void transferApprovalAutoEffective() {
        long emp = onboard("FLOW-TRANSFER-01", "异动联动员工", 0, LocalDate.of(2026, 1, 1));
        long formId = transferApply(emp, deptMkt, posMkt);
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
        assertThat(workStatusOf(emp)).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "select department_id from hros_employee where id = ?", Long.class, emp))
                .isEqualTo(deptMkt);
        assertThat(jdbc.queryForObject(
                "select status from hros_employee_transfer where approval_form_id = ?",
                Integer.class, formId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from hros_emp_career where employee_id = ? and record_type = 2",
                Integer.class, emp)).isEqualTo(1);
    }

    @Test
    @DisplayName("TR02 异动审批驳回 = 主档保持原部门岗位, 单据保持待生效")
    void transferRejectKeepsRoster() {
        long emp = onboard("FLOW-TRANSFER-02", "异动驳回员工", 0, LocalDate.of(2026, 1, 1));
        long formId = transferApply(emp, deptMkt, posMkt);
        rejectAtFirst(formId);
        assertThat(formStatus(formId)).isEqualTo(3);
        assertThat(jdbc.queryForObject(
                "select department_id from hros_employee where id = ?", Long.class, emp))
                .isEqualTo(deptTech);
        assertThat(jdbc.queryForObject(
                "select status from hros_employee_transfer where approval_form_id = ?",
                Integer.class, formId)).isEqualTo(0);
    }

    // ==== helpers ====

    /** 待入职员工 (只建档不确认, 停在 -1) */
    private long pendingIntent(String empNo, String name, int probationMonths) {
        String saved = post("/api/personnel/employee/save", Map.of(
                "empNo", empNo, "empName", name, "sex", 1,
                "departmentId", String.valueOf(deptTech),
                "positionId", String.valueOf(posDev),
                "hireDate", "2026-11-01", "probationMonths", probationMonths));
        assertThat(code(saved)).isEqualTo("OK");
        return Long.parseLong(dataValue(saved, "id"));
    }

    /** 人事侧发起转正审批 (approverUserIds 必填占位, V216 默认链命中后 choiceIds 不消费) */
    private long formalApply(long emp, String formalDate) {
        String resp = post("/api/personnel/employee/formal-apply", Map.of(
                "id", String.valueOf(emp), "formalDate", formalDate,
                "approverUserIds", List.of(String.valueOf(seedApproverId()))));
        assertThat(code(resp)).isEqualTo("OK");
        return jdbc.queryForObject(
                "select approval_form_id from hros_emp_formal_task "
                        + "where employee_id = ? and status = 0", Long.class, emp);
    }

    /** 人事侧发起异动审批 (调岗=1, 挂 V216 同款默认链) */
    private long transferApply(long emp, long toDept, long toPos) {
        String resp = post("/api/personnel/transfer/apply", Map.of(
                "employeeId", String.valueOf(emp), "taskType", 1,
                "newDepartmentId", String.valueOf(toDept),
                "newPositionId", String.valueOf(toPos),
                "effectiveDate", "2026-11-03", "changeReason", "联动测试",
                "submitApproval", true,
                "approverUserIds", List.of(String.valueOf(seedApproverId()))));
        assertThat(code(resp)).isEqualTo("OK");
        return jdbc.queryForObject(
                "select approval_form_id from hros_employee_transfer "
                        + "where employee_id = ? and status = 0", Long.class, emp);
    }

    private Map<String, Object> hireExt(long emp) {
        return Map.of("employeeId", String.valueOf(emp));
    }
}
