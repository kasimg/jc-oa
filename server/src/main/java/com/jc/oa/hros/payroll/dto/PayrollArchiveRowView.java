package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;

/** 档案台账行 (一员工一行: 当前生效版本月工资标准 + 版本数) */
public record PayrollArchiveRowView(
        Long employeeId,
        String employeeName,
        BigDecimal currentTotal,
        Integer versionCount,
        String latestEnableDate) {
}
