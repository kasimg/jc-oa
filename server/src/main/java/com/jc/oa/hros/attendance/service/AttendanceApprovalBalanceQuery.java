package com.jc.oa.hros.attendance.service;

import com.jc.oa.hros.approval.consult.ApprovalLeaveBalanceQuery;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤余额读窗口 (数据域清欠期② K 型搬家 2026-11-07): 实现 approval 域端口
 * {@link ApprovalLeaveBalanceQuery}, 委托余额账本 {@link AttendanceBalanceLedgerSupport} ——
 * 调休余额分钟与天制额度余额口径单源考勤域 (与回写扣减/余额调整/余额读面同一
 * logsAfterClear 账本真身), 审批发起预检经端口消费。
 * 包C 跨域 SQL 收窄: sys_user→员工桥接改经同域 {@link AttendanceEmployeeRefMapper} 投影先解
 * (账号未绑定/未删行内唯一索引 uk_hros_employee_sys_user 兜底取 id 最小一行; 查无 = 无账折 0,
 * 语义对齐原 join 桥 miss 的 coalesce 空集/limit 空行), 只吃员工 id。
 * (2026-11-08 额度镜像退役刀: 原委托 mapper SQL 聚合镜像已删, 改走账本 Java 真身,
 * 与 AdjustWriteService.remainingMinutes / LedgerSupport.balanceAfter 三口同源。)
 */
@Service
@RequiredArgsConstructor
public class AttendanceApprovalBalanceQuery implements ApprovalLeaveBalanceQuery {

    private final AttendanceBalanceLedgerSupport ledger;
    private final AttendanceEmployeeRefMapper employeeRefMapper;

    @Override
    @Transactional(readOnly = true)
    public long compensatoryMinutesOf(Long sysUserId, int statYear) {
        Long employeeId = employeeIdOf(sysUserId);
        return employeeId == null ? 0L
                : ledger.compensatoryMinutesOf(employeeId, statYear);
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal balanceDaysOf(Long sysUserId, int leaveType, int statYear) {
        Long employeeId = employeeIdOf(sysUserId);
        return employeeId == null ? BigDecimal.ZERO
                : ledger.balanceAfter(employeeId, leaveType, statYear);
    }

    /** 账号→员工 id (未绑定 = null, 调用方折 0; 投影自带 deleted=false + id 最小兜底) */
    private Long employeeIdOf(Long sysUserId) {
        AttendanceEmployeeRefMapper.EmployeeBaseRow row =
                employeeRefMapper.employeeBaseBySysUserId(sysUserId == null ? 0L : sysUserId);
        return row == null ? null : row.employeeId();
    }
}
