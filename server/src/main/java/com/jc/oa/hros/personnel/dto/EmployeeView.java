package com.jc.oa.hros.personnel.dto;

/** 员工花名册行视图 (列表/写端点回读共用; Long 键由全局 Jackson 序列化为字符串, 日期出 ISO 字符串)。 */
public record EmployeeView(
        Long id,
        String empNo,
        String empName,
        Integer sex,
        String sexText,
        String mobile,
        String email,
        Long departmentId,
        String departmentName,
        Long positionId,
        String positionName,
        Integer workType,
        String workTypeText,
        Integer workStatus,
        String workStatusText,
        String hireDate,
        Integer probationMonths,
        String formalDate,
        String birthday,
        String leaveDate,
        String leaveTypeText,
        String remark) {
}
