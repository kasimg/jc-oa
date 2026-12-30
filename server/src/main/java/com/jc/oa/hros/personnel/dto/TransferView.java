package com.jc.oa.hros.personnel.dto;

/** 异动单行视图 (新部门/新岗位名参数化传入, 查无对应维行折空串)。 */
public record TransferView(
        Long id,
        Long employeeId,
        String employeeName,
        Integer taskType,
        String taskTypeText,
        Long newDepartmentId,
        String newDepartmentName,
        Long newPositionId,
        String newPositionName,
        String effectiveDate,
        String changeReason,
        Integer status,
        String statusText) {
}
