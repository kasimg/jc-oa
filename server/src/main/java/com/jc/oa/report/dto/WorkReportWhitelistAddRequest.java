package com.jc.oa.report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 加入工作汇报白名单请求 (POST /api/work-report/whitelist/add)。 */
public record WorkReportWhitelistAddRequest(
        @NotBlank String employeeId,
        @Size(max = 200) String reason) {
}