package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/personnel/leave/cancel 请求体 (原站 cancel_leave 口径: empId + ctype;
 * ctype 是列表 tab 码, 仅契约兼容, 回滚目标取离职单 before_status)。
 */
public record LeaveCancelRequest(
        @NotBlank(message = "员工 id 为必填") String empId,
        Integer ctype,
        String approvalSubmitId) {
}
