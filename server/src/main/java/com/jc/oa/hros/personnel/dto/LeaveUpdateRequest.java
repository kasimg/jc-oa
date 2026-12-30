package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/personnel/leave/update 请求体 (调整离职信息: 待确认单改类型/原因/日期/备注)。
 * 形态照目标站 p21 行内「调整离职信息」; 仅 confirm_status=0 可改, 校验同发起离职。
 * 刀⑤ D36: 原因类别选填 (空 = 清空类别, 非空才校验合法)。
 */
public record LeaveUpdateRequest(
        @NotBlank(message = "离职单 id 为必填") String id,
        @NotNull(message = "离职类型为必填") Integer leaveType,
        Integer leaveReason,
        @Size(max = 200, message = "原因说明过长") String leaveReasonDesc,
        @NotBlank(message = "离职日期为必填") @Size(max = 20, message = "离职日期过长") String leaveDate,
        @Size(max = 500, message = "备注过长") String remark) {
}
