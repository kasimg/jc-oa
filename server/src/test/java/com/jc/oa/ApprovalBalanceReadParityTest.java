package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.attendance.service.AttendanceApprovalBalanceQuery;
import com.jc.oa.hros.attendance.service.AttendanceBalanceLedgerSupport;
import com.jc.oa.hros.attendance.service.AttendanceLeaveBalanceAdjustWriteService;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 额度镜像退役守卫 (2026-11-08 额度镜像退役刀): 额度读口径三口同源单点
 * {@link AttendanceBalanceLedgerSupport} (logsAfterClear V146/V201 清零翻篇真身) ——
 * 审批端口窗口 (sys_user 视角, 桥接经 AttendanceEmployeeRefMapper) 与考勤写侧读面
 * (employee_id 视角: AdjustWriteService.remainingMinutes / LedgerSupport.balanceAfter)
 * 对同一账本必须读出同值。原 mapper SQL 聚合镜像已删 (与 web leave-estimate.ts 折算镜像
 * 刀B 退役同日不同刀), 桥接/码值/翻篇口径谁改本测试红。
 */
class ApprovalBalanceReadParityTest extends AttendanceTestSupport {

    @Autowired
    private AttendanceApprovalBalanceQuery approvalWindow;
    @Autowired
    private AttendanceLeaveBalanceAdjustWriteService adjustService;
    @Autowired
    private AttendanceBalanceLedgerSupport ledger;

    private long emp;
    private long sysUserId;
    private int year;

    @BeforeEach
    void bindAccount() {
        emp = employee(null);
        account(emp);
        sysUserId = idOf("select sys_user_id from hros_employee where id = " + emp);
        year = LocalDate.now().getYear();
    }

    /** 直插流水 (append-only 账本; days 恒 NOT NULL, minutes 默认 0) */
    private void log(long empId, int leaveType, int changeType, String days, int minutes) {
        jdbc.update("insert into hros_leave_balance_log "
                        + "(employee_id, leave_type, stat_year, change_type, days, minutes) "
                        + "values (?, ?, ?, ?, ?, ?)",
                empId, leaveType, year, changeType, new BigDecimal(days), minutes);
    }

    @Test
    @DisplayName("调休分钟账: 审批窗口 == 考勤写侧读面同值, 清零(4)前流水不计")
    void compensatory_minutes_same_through_window_and_truth() {
        log(emp, 6, 5, "0", 120);
        log(emp, 6, 4, "0", 0);
        log(emp, 6, 5, "0", 480);
        assertThat(approvalWindow.compensatoryMinutesOf(sysUserId, year)).isEqualTo(480L);
        assertThat(approvalWindow.compensatoryMinutesOf(sysUserId, year))
                .isEqualTo(adjustService.remainingMinutes(emp, year))
                .isEqualTo(ledger.compensatoryMinutesOf(emp, year));
    }

    @Test
    @DisplayName("天制账: 授予兜旧列 granted_days, 清零(4)与封账(7)都翻篇, 三口同值")
    void day_ledger_same_through_window_and_truth() {
        jdbc.update("insert into hros_leave_balance (employee_id, leave_type, stat_year, granted_days) "
                + "values (?, 1, ?, 5)", emp, year);
        log(emp, 1, 2, "-2", 0);
        log(emp, 1, 4, "0", 0);
        log(emp, 1, 2, "1", 0);
        log(emp, 1, 7, "0", 0);
        log(emp, 1, 2, "-1", 0);
        assertThat(approvalWindow.balanceDaysOf(sysUserId, 1, year))
                .isEqualByComparingTo(new BigDecimal("4"))
                .isEqualByComparingTo(ledger.balanceAfter(emp, 1, year));
    }

    @Test
    @DisplayName("未绑定账号 (查无员工档案) 折 0, 端口查无语义保持")
    void unbound_account_reads_zero() {
        assertThat(approvalWindow.compensatoryMinutesOf(999_999_999L, year)).isZero();
        assertThat(approvalWindow.balanceDaysOf(999_999_999L, 1, year))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }
}
