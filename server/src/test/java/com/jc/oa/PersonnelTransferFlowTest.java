package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 异动单集成测试: 发起 (旧值快照/单号/在途唯一/无变化/日期闸) → 撤销幂等 → 再发确认
 * (主档写回 + 任职段收口开新段 + 中文 content) → 已生效不可撤 → 批量删 (含已生效)。
 */
class PersonnelTransferFlowTest extends PersonnelFlowTestSupport {

    @Test
    void applyCancelAndGuardCodes() {
        LocalDate hire = OaTime.today().minusDays(30);
        long id = onboard("FLOW-TRANSFER", "流程异动", 0, hire);
        LocalDate effective = OaTime.today().plusDays(5);

        String applied = applyTransfer(id, deptMkt, posMkt, 1, effective);
        assertThat(code(applied)).isEqualTo("OK");
        long slipId = Long.parseLong(dataValue(applied, "id"));
        assertThat(number(applied, "status")).isZero();
        assertThat(jdbc.queryForObject(
                "select task_number from hros_employee_transfer where id = ?",
                String.class, slipId)).startsWith("TR");
        assertThat(dataValue(applied, "employeeName")).isEqualTo("流程异动");

        assertThat(code(applyTransfer(id, deptMkt, posMkt, 1, effective))).isEqualTo("PER-1042");

        String cancelled = post("/api/personnel/transfer/cancel",
                Map.of("id", String.valueOf(slipId), "reason", "误操作"));
        assertThat(code(cancelled)).isEqualTo("OK");
        assertThat(number(cancelled, "status")).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "select cancel_reason from hros_employee_transfer where id = ?",
                String.class, slipId)).isEqualTo("误操作");
        String cancelledAgain = post("/api/personnel/transfer/cancel",
                Map.of("id", String.valueOf(slipId)));
        assertThat(code(cancelledAgain)).isEqualTo("OK");
        assertThat(number(cancelledAgain, "status")).isEqualTo(2);

        assertThat(code(applyTransfer(id, deptTech, null, 1, effective))).isEqualTo("PER-1046");
        assertThat(code(applyTransfer(id, deptMkt, null, 1, hire))).isEqualTo("PER-1047");
        assertThat(code(applyTransfer(id, null, null, 1, effective))).isEqualTo("PER-1041");
        assertThat(code(applyTransfer(id, deptMkt, null, 9, effective))).isEqualTo("PER-1040");
    }

    @Test
    void confirmWritesRosterCareerAndBatchDelete() {
        long id = onboard("FLOW-CONFIRM", "流程生效", 0, OaTime.today().minusDays(30));
        LocalDate effective = OaTime.today().plusDays(5);
        String reapplied = applyTransfer(id, deptMkt, null, 2, effective);
        assertThat(code(reapplied)).isEqualTo("OK");
        long confirmedId = Long.parseLong(dataValue(reapplied, "id"));

        String confirmed = post("/api/personnel/transfer/confirm",
                Map.of("id", String.valueOf(confirmedId)));
        assertThat(code(confirmed)).isEqualTo("OK");
        assertThat(number(confirmed, "status")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select department_id from hros_employee where id = ?",
                Long.class, id)).isEqualTo(deptMkt);

        assertCareerSegments(id, effective);
        assertEffectiveRecord(id);

        assertThat(code(post("/api/personnel/transfer/cancel",
                Map.of("id", String.valueOf(confirmedId))))).isEqualTo("PER-1049");

        String deleted = post("/api/personnel/transfer/batch-delete",
                Map.of("ids", List.of(String.valueOf(confirmedId))));
        assertThat(code(deleted)).isEqualTo("OK");
        assertThat(number(deleted, "successCount")).isEqualTo(1);
        assertThat(rows(get("/api/personnel/transfer/records?employeeId=" + id))).isEmpty();
    }

    @Test
    void pendingTransferBlocksLeaveApply() {
        long id = onboard("FLOW-BLOCK", "流程挡离职", 0, OaTime.today().minusDays(30));
        assertThat(code(applyTransfer(id, deptMkt, null, 1, OaTime.today().plusDays(3))))
                .isEqualTo("OK");
        String leave = post("/api/personnel/leave/apply", Map.of("employeeId", String.valueOf(id),
                "leaveType", 4, "leaveReason", 19,
                "leaveDate", OaTime.DATE.format(OaTime.today().plusDays(5))));
        assertThat(code(leave)).isEqualTo("PER-1045");
    }

    /** 入职段按生效日收口 + 异动段同日开段 (确认异动后的任职记录双段形状) */
    private void assertCareerSegments(long id, LocalDate effective) {
        List<Map<String, Object>> careers = plainRows(
                get("/api/personnel/employee/careers?id=" + id));
        assertThat(careers).hasSize(2);
        assertThat(careers).anySatisfy(row -> {
            assertThat(String.valueOf(row.get("recordType"))).isEqualTo("1");
            assertThat(String.valueOf(row.get("endDt"))).isEqualTo(OaTime.DATE.format(effective));
        });
        assertThat(careers).anySatisfy(row -> {
            assertThat(String.valueOf(row.get("recordType"))).isEqualTo("2");
            assertThat(String.valueOf(row.get("depId"))).isEqualTo(String.valueOf(deptMkt));
            assertThat(String.valueOf(row.get("startDt"))).isEqualTo(OaTime.DATE.format(effective));
        });
    }

    /** 异动记录行: 原站码 taskStatus=2 已生效 + 单号 + 中文 content */
    private void assertEffectiveRecord(long id) {
        List<Map<String, Object>> records = rows(get(
                "/api/personnel/transfer/records?employeeId=" + id + "&taskStatus=2"));
        assertThat(records).hasSize(1);
        assertThat(String.valueOf(records.get(0).get("taskNumber"))).startsWith("TR");
        assertThat(String.valueOf(records.get(0).get("content")))
                .contains("部门由技术部变更为商务部"); // V163 起种子 SEED-MKT 名为商务部 (原名市场部)
    }

    /** 发起异动 (部门/岗位可空 = 不改; 空值键不落 body, 对齐端点可空语义) */
    private String applyTransfer(long employeeId, Long deptId, Long posId, int taskType,
            LocalDate effectiveDate) {
        Map<String, Object> body = new HashMap<>();
        body.put("employeeId", String.valueOf(employeeId));
        body.put("taskType", taskType);
        body.put("effectiveDate", OaTime.DATE.format(effectiveDate));
        if (deptId != null) {
            body.put("newDepartmentId", String.valueOf(deptId));
        }
        if (posId != null) {
            body.put("newPositionId", String.valueOf(posId));
        }
        return post("/api/personnel/transfer/apply", body);
    }
}
