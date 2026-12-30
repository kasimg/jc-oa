package com.jc.oa.hros.attendance.dto;

import java.math.BigDecimal;

/**
 * 假期余额行视图 (V146: grantedDays 升 BigDecimal 半天粒度; used/remaining 流水派生;
 * 负 remaining = 显式超休〔自研定案, V113 沿革〕)。
 * V201 remainingMinutes: 调休假 (code 6) 余额按分钟 (Σ流水 minutes, B4); 其余假种 null。
 */
public record AttendanceLeaveBalanceView(
        Long id,
        Long employeeId,
        String employeeName,
        Integer leaveType,
        String leaveTypeText,
        Integer statYear,
        BigDecimal grantedDays,
        BigDecimal usedDays,
        BigDecimal remainingDays,
        String remark,
        Integer remainingMinutes) {
}
