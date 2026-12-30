package com.jc.oa;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 假期余额多选员工批量写 (2026-12-25): 分配额度 save-batch 与手动调整 adjust-batch。
 * 同假种/年度/动作/天数一次作用于所选员工, 同一事务 —— 任一员工失败 (已有行 ATT-1042 /
 * 扣减超余 ATT-1071) 整批回滚, 不留部分成功。
 */
class AttendanceBalanceBatchWriteFlowTest extends AttendanceTestSupport {

    @Test
    @DisplayName("批量分配额度: 多选员工一次建账; 任一员工已有行整批回滚 (ATT-1042)")
    void batchSaveAllOrRollback() {
        long e1 = employee(null);
        long e2 = employee(null);
        String ok = post("/api/attendance/leave-balance/save-batch", Map.of(
                "employeeIds", List.of(String.valueOf(e1), String.valueOf(e2)),
                "leaveType", 5, "year", "2026", "grantedDays", 5, "remark", "批量分配"));
        assertOk(ok);
        assertThat(balanceCount(e1, 5, 2026)).isEqualTo(1);
        assertThat(balanceCount(e2, 5, 2026)).isEqualTo(1);
        assertThat(balanceGranted(e1, 5, 2026)).isEqualByComparingTo("5");
        assertThat(balanceGranted(e2, 5, 2026)).isEqualByComparingTo("5");

        long e3 = employee(null);
        assertOk(post("/api/attendance/leave-balance/save", Map.of(
                "employeeId", String.valueOf(e3), "leaveType", 5, "year", "2026",
                "grantedDays", 2)));
        long e4 = employee(null);
        // e4 先插成功, 随后 e3 重复 → 整批回滚, e4 不得落库
        String dup = post("/api/attendance/leave-balance/save-batch", Map.of(
                "employeeIds", List.of(String.valueOf(e4), String.valueOf(e3)),
                "leaveType", 5, "year", "2026", "grantedDays", 6));
        assertThat(code(dup)).isEqualTo("ATT-1042");
        assertThat(balanceCount(e4, 5, 2026)).isZero();
        assertThat(balanceGranted(e3, 5, 2026)).isEqualByComparingTo("2");
    }

    @Test
    @DisplayName("批量手动调整: 多选员工一次生效; 任一员工扣减超余整批回滚 (ATT-1071)")
    void batchAdjustAllOrRollback() {
        long e1 = employee(null);
        long e2 = employee(null);
        assertOk(post("/api/attendance/leave-balance/adjust-batch", Map.of(
                "employeeIds", List.of(String.valueOf(e1), String.valueOf(e2)),
                "leaveType", 5, "statYear", 2026, "action", 1, "days", 3,
                "remark", "批量发放")));
        assertThat(logDays(e1, 5, 2026)).isEqualByComparingTo("3");
        assertThat(logDays(e2, 5, 2026)).isEqualByComparingTo("3");

        long e3 = employee(null);
        long e4 = employee(null);
        assertOk(post("/api/attendance/leave-balance/adjust", Map.of(
                "employeeId", String.valueOf(e3), "leaveType", 5, "statYear", 2026,
                "action", 1, "days", 2, "remark", "预置")));
        int beforeLogs = logCount(e3);
        // e3 扣减成功, e4 余额不足 → 整批回滚, e3 流水/余额不动
        String fail = post("/api/attendance/leave-balance/adjust-batch", Map.of(
                "employeeIds", List.of(String.valueOf(e3), String.valueOf(e4)),
                "leaveType", 5, "statYear", 2026, "action", 2, "days", 1,
                "remark", "批量扣减"));
        assertThat(code(fail)).isEqualTo("ATT-1071");
        assertThat(logCount(e3)).isEqualTo(beforeLogs);
        assertThat(logDays(e3, 5, 2026)).isEqualByComparingTo("2");
        assertThat(logCount(e4)).isZero();
    }

    private int balanceCount(long empId, int leaveType, int year) {
        return jdbc.queryForObject(
                "select count(*) from hros_leave_balance where deleted = false "
                        + "and employee_id = ? and leave_type = ? and stat_year = ?",
                Integer.class, empId, leaveType, year);
    }

    private BigDecimal balanceGranted(long empId, int leaveType, int year) {
        return jdbc.queryForObject(
                "select coalesce(sum(granted_days_new), 0) from hros_leave_balance where deleted = false "
                        + "and employee_id = ? and leave_type = ? and stat_year = ?",
                BigDecimal.class, empId, leaveType, year);
    }

    private BigDecimal logDays(long empId, int leaveType, int year) {
        return jdbc.queryForObject(
                "select coalesce(sum(days), 0) from hros_leave_balance_log where deleted = false "
                        + "and employee_id = ? and leave_type = ? and stat_year = ?",
                BigDecimal.class, empId, leaveType, year);
    }

    private int logCount(long empId) {
        return jdbc.queryForObject(
                "select count(*) from hros_leave_balance_log where deleted = false and employee_id = ?",
                Integer.class, empId);
    }
}