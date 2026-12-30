package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 离职单集成测试: 申请挂待离职 → 未来日期不可确认 (PER-1026) → 放弃回 before_status →
 * 撤销/放弃无单报错 → 撤销回指定在职态 → 日期到点确认 3→4 → 重复确认 PER-1025。
 */
class PersonnelLeaveFlowTest extends PersonnelFlowTestSupport {

    @Test
    void leaveApplyPendingCancelAndDateGate() {
        long id = onboard("FLOW-LEAVE", "流程离职", 1, OaTime.today().minusDays(10));
        String future = OaTime.DATE.format(OaTime.today().plusDays(5));

        String applied = post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(id), "leaveType", 4, "leaveReason", 19,
                "leaveDate", future));
        assertThat(code(applied)).isEqualTo("OK");
        long slipId = Long.parseLong(dataValue(applied, "id"));
        assertThat(number(applied, "confirmStatus")).isZero();
        assertThat(workStatusOf(id)).isEqualTo(3);

        assertThat(code(post("/api/personnel/leave/confirm",
                Map.of("id", String.valueOf(slipId))))).isEqualTo("PER-1026");

        List<Map<String, Object>> onLeave = rows(
                get("/api/personnel/leave/on-leave-list?keyword=FLOW-LEAVE"));
        assertThat(onLeave).hasSize(1);
        assertThat(String.valueOf(onLeave.get(0).get("empName"))).isEqualTo("流程离职");
        assertThat(String.valueOf(onLeave.get(0).get("leaveDate"))).isEqualTo(future);

        String cancelled = post("/api/personnel/leave/cancel",
                Map.of("empId", String.valueOf(id)));
        assertThat(code(cancelled)).isEqualTo("OK");
        assertThat(workStatusOf(id)).isEqualTo(1);
        assertThat(rows(get("/api/personnel/leave/on-leave-list?keyword=FLOW-LEAVE"))).isEmpty();
    }

    @Test
    void leaveRevokeAndConfirmToLeft() {
        long id = onboard("FLOW-REVOKE", "流程撤销", 1, OaTime.today().minusDays(10));
        String today = OaTime.DATE.format(OaTime.today());
        String applied = post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(id), "leaveType", 3, "leaveReason", 31,
                "leaveDate", today));
        assertThat(code(applied)).isEqualTo("OK");
        long slipId = Long.parseLong(dataValue(applied, "id"));

        String revoked = post("/api/personnel/leave/revoke",
                Map.of("id", String.valueOf(id), "workStatus", 2));
        assertThat(code(revoked)).isEqualTo("OK");
        assertThat(workStatusOf(id)).isEqualTo(2);
        assertThat(code(post("/api/personnel/leave/confirm",
                Map.of("id", String.valueOf(slipId))))).isEqualTo("PER-1027");
        assertThat(code(post("/api/personnel/leave/revoke",
                Map.of("id", String.valueOf(id), "workStatus", 2)))).isEqualTo("PER-1029");
        assertThat(code(post("/api/personnel/leave/revoke",
                Map.of("id", String.valueOf(id), "workStatus", 3)))).isEqualTo("PER-1028");

        String again = post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(id), "leaveType", 4, "leaveReason", 19,
                "leaveDate", today));
        assertThat(code(again)).isEqualTo("OK");
        long finalSlip = Long.parseLong(dataValue(again, "id"));
        assertThat(code(post("/api/personnel/leave/confirm",
                Map.of("id", String.valueOf(finalSlip))))).isEqualTo("OK");
        assertThat(workStatusOf(id)).isEqualTo(4);
        assertThat(code(post("/api/personnel/leave/confirm",
                Map.of("id", String.valueOf(finalSlip))))).isEqualTo("PER-1025");

        List<Map<String, Object>> histories = rows(
                get("/api/personnel/employee/hr-history?employeeId=" + id));
        assertThat(histories).anySatisfy(row ->
                assertThat(String.valueOf(row.get("content"))).contains("已办理离职"));
    }

    @Test
    void batchLeaveToleratesRowErrorsAndSweepMovesDueEmployees() {
        long due = onboard("FLOW-DUE", "流程到期", 1, OaTime.today().minusDays(20));
        String dueApplied = post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(due), "leaveType", 4, "leaveReason", 19,
                "leaveDate", OaTime.DATE.format(OaTime.today().minusDays(1))));
        assertThat(code(dueApplied)).isEqualTo("OK");

        long first = onboard("FLOW-BATCH1", "流程批量甲", 0, OaTime.today().minusDays(20));
        long second = onboard("FLOW-BATCH2", "流程批量乙", 0, OaTime.today().minusDays(20));
        String batch = post("/api/personnel/leave/batch", Map.of(
                "empIds", List.of(String.valueOf(first), String.valueOf(second)),
                "leaveType", 4, "leaveReason", 19,
                "leaveDate", OaTime.DATE.format(OaTime.today().plusDays(7))));
        assertThat(code(batch)).isEqualTo("OK");
        assertThat(number(batch, "successCount")).isEqualTo(2);
        assertThat(number(batch, "errorCount")).isZero();
        assertThat(workStatusOf(first)).isEqualTo(3);
        assertThat(workStatusOf(second)).isEqualTo(3);

        String partial = post("/api/personnel/leave/batch", Map.of(
                "empIds", List.of(String.valueOf(first), "99999999"),
                "leaveType", 4, "leaveReason", 19,
                "leaveDate", OaTime.DATE.format(OaTime.today().plusDays(8))));
        assertThat(code(partial)).isEqualTo("OK");
        assertThat(number(partial, "successCount")).isZero();
        assertThat(number(partial, "errorCount")).isEqualTo(2);

        assertThat(lifecycle.sweepLeaveDates()).isGreaterThanOrEqualTo(1);
        assertThat(workStatusOf(due)).isEqualTo(4);
        assertThat(jdbc.queryForObject(
                "select confirm_status from hros_employee_leave where employee_id = ?",
                Integer.class, due)).isEqualTo(1);
        assertThat(workStatusOf(first)).isEqualTo(3);

        String revokeFirst = post("/api/personnel/leave/revoke",
                Map.of("id", String.valueOf(first), "workStatus", 2));
        assertThat(code(revokeFirst)).isEqualTo("OK");
        assertThat(workStatusOf(first)).isEqualTo(2);
    }

    @Test
    @DisplayName("刀⑤ T9/T10 人事入口只许被动: 主动拒 PER-1116; 被动类别留空拒 PER-1117; 类别非法拒 PER-1021")
    void hrEntryPassiveOnly() {
        long id = onboard("FLOW-HR-PASSIVE", "流程被动", 1, OaTime.today().minusDays(10));
        String date = OaTime.DATE.format(OaTime.today().plusDays(3));
        assertThat(code(post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(id), "leaveType", 1, "leaveReason", 19,
                "leaveDate", date)))).isEqualTo("PER-1116");
        assertThat(code(post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(id), "leaveType", 4,
                "leaveDate", date)))).isEqualTo("PER-1117");
        assertThat(code(post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(id), "leaveType", 4, "leaveReason", 99,
                "leaveDate", date)))).isEqualTo("PER-1021");
        assertThat(code(post("/api/personnel/leave/batch", Map.of(
                "empIds", List.of(String.valueOf(id)), "leaveType", 1, "leaveReason", 19,
                "leaveDate", date)))).isEqualTo("PER-1116");
    }

    @Test
    @DisplayName("刀⑤ T3 调整离职信息: 类别留空可保存并显式清 NULL, 原因说明保留")
    void updateClearsReasonExplicitly() {
        long id = onboard("FLOW-UPDATE", "流程调整", 1, OaTime.today().minusDays(10));
        String today = OaTime.DATE.format(OaTime.today().plusDays(2));
        String applied = post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(id), "leaveType", 4, "leaveReason", 31,
                "leaveDate", today));
        assertThat(code(applied)).isEqualTo("OK");
        String slipId = dataValue(applied, "id");
        String updated = post("/api/personnel/leave/update", Map.of(
                "id", slipId, "leaveType", 4, "leaveReasonDesc", "写出说明", "leaveDate", today));
        assertThat(code(updated)).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select leave_reason from hros_employee_leave where id = ?",
                Integer.class, Long.parseLong(slipId))).isNull();
        assertThat(jdbc.queryForObject(
                "select leave_reason_desc from hros_employee_leave where id = ?",
                String.class, Long.parseLong(slipId))).isEqualTo("写出说明");
    }
}
