package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 基地花名册定薪台账行 (按基地实时在职花名册 + 本基地 zone=2 定薪档案装配; 严禁引用总部定薪)。
 */
public record PayrollBaseRosterArchiveView(
        long employeeId,
        String empNo,
        String employeeName,
        String deptName,
        BigDecimal currentTotal,
        int versionCount,
        String latestEnableDate,
        List<ItemAmount> items) {

    /** 个人定薪各固定基准项当前金额 */
    public record ItemAmount(long itemId, String itemName, BigDecimal amount) {
    }
}
