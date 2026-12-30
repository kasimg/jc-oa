package com.jc.oa.hros.personnel.dto;

/** 异动单行 (记录列表口径: old/new 成对快照 + 单号 + 中文 content, 原站 transfer_record 行内核)。 */
public record TransferRecordView(
        long id,
        long employeeId,
        String employeeName,
        Integer taskType,
        String taskTypeText,
        String taskDate,
        Integer taskStatus,
        String taskStatusText,
        Long oldDepartmentId,
        String oldDepartmentName,
        Long newDepartmentId,
        String newDepartmentName,
        Long oldPositionId,
        String oldPositionName,
        Long newPositionId,
        String newPositionName,
        String taskNumber,
        String content,
        String changeReason,
        String cancelReason) {
}
