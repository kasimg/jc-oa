package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 离职结算成员圈定端到端 (V284 D11; V292 整组封账刀改口径; 夹具口径见 PayrollEngineTestSupport):
 * 计薪圈人 = 考勤组当月封账名单快照 —— 已确认最后工作日落在计薪月的离职者在册进单 (生成/补建两路同规),
 * 早于月初的已离职者不进快照; 逐人落档闸 SAL-1113 退役, 离职者无月报也照算。
 */
class PayrollLeaveSettlementFlowTest extends PayrollEngineTestSupport {

    @Test
    @DisplayName("D11/D29 圈人: 快照含最后工作日 10-10 的离职者, 不含 9-20 已离职者 (补建同规)")
    void settledLeaverIncludedInMonthlyBatch() {
        long kept = member(2024, 1, 5);
        seed(kept, 21, 0, 0, "0", "0", 0);
        long currentLeaver = leaver(LocalDate.of(2026, 10, 10));
        seed(currentLeaver, 21, 0, 0, "0", "0", 0);
        long priorLeaver = leaver(LocalDate.of(2026, 9, 20));

        seedSealedMonth(v7GroupId);
        assertThat(countMonthly(currentLeaver)).as("当月离职者在快照内进单").isEqualTo(1);
        assertThat(countMonthly(priorLeaver)).as("上月已离职者不进快照").isZero();

        // 补建路径: 删当月离职者单据 → 重算按快照补回他 (上月已离职者仍不进)
        jdbc.update("delete from hros_sal_monthly where employee_id = ? and stat_year = ? and stat_month = ?",
                currentLeaver, YEAR, MONTH);
        String calc = post("/api/payroll/monthly/calculate", period(v7GroupId));
        assertThat(code(calc)).as(calc).isEqualTo("OK");
        assertThat(countMonthly(currentLeaver)).as("重算补建补回当月离职者").isEqualTo(1);
        assertThat(countMonthly(priorLeaver)).as("重算补建不补上月已离职者").isZero();
    }

    @Test
    @DisplayName("落档闸退役: 离职者 10 月无月报也照算 (封账闸替代逐人 archive_status)")
    void leaveWithoutAttendanceNoLongerBlocks() {
        long leaver = leaver(LocalDate.of(2026, 10, 10));
        seedSealedMonth(v7GroupId);
        String calc = post("/api/payroll/monthly/calculate", period(v7GroupId));
        assertThat(code(calc)).as(calc).isEqualTo("OK");
        assertThat(countMonthly(leaver)).isEqualTo(1);
    }

    /** 造离职者: 入职 2024-01-05 挂 v7 组 + 考勤组, 置已离职 + 已确认离职单 (最后工作日 leaveDate) */
    private long leaver(LocalDate leaveDate) {
        long id = member(2024, 1, 5);
        jdbc.update("update hros_employee set work_status = 4 where id = ?", id);
        jdbc.update("""
                insert into hros_employee_leave (employee_id, leave_type, leave_reason, apply_date,
                    leave_date, confirm_status)
                values (?, 1, 1, ?, ?, 1)
                """, id, leaveDate, leaveDate);
        return id;
    }

    private int countMonthly(long employeeId) {
        return jdbc.queryForObject("select count(*) from hros_sal_monthly where employee_id = ? "
                + "and stat_year = ? and stat_month = ? and deleted = false", Integer.class,
                employeeId, YEAR, MONTH);
    }
}