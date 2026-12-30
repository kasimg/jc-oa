package com.jc.oa.hros.payroll.dto;

/**
 * 按员工反查所属薪资组出参行 (GET /api/payroll/group-of-employee)。
 * found=false 时 group=null (未挂组 = 正常业务态, 非「查无」报错);
 * 员工 id 非法折 found=false + employeeId=null (读侧「未筛选」口径, 同考勤)。
 */
public record PayrollGroupOfEmployeeView(
        Long employeeId,
        boolean found,
        PayrollGroupView group) {
}
