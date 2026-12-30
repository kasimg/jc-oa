package com.jc.oa.hros.payroll.dto;

/** 薪资组成员行视图 (挂组顺序 id 升序; 员工被删后名字折空串不炸列表)。 */
public record PayrollMemberView(
        Long employeeId,
        String employeeName) {
}
