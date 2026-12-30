package com.jc.oa.report.dto;

import jakarta.validation.constraints.NotBlank;

/** 移出工作汇报白名单请求 (POST /api/work-report/whitelist/remove)。 */
public record WorkReportWhitelistRemoveRequest(@NotBlank String employeeId) {
}