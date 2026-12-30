package com.jc.oa.hros.org.dto;

/**
 * 部门直属在职员工行 (原站 v1/department/employee_list 的本仓形态):
 * 只出列表必需字段, 手机/邮箱等敏感列不收 (组织侧只用员工身份与岗位/状态)。
 */
public record DepartmentEmployeeView(long id, String empNo, String empName,
        String positionName, String statusText) {
}
