package com.jc.oa.report.dto;

import java.time.LocalDateTime;

/** 工作汇报白名单行视图 (管理弹窗列表)。 */
public record WorkReportWhitelistRowView(
        Long employeeId,
        String employeeName,
        String reason,
        String operatorName,
        LocalDateTime createdAt) {
}