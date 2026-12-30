package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/personnel/employee/formal-apply 请求体 (发起转正审批: 建待确认转正单 + 审批单)。
 * 形态照目标站 p18「审批状态」列: 审批中期间员工保持试用, 审批通过后 HR 仍走确认转正
 * (纯展示不闸, doFormalize 会把待确认单就地升为已确认)。
 */
public record FormalApplyRequest(
        @NotBlank(message = "id 为必填") String id,
        @NotBlank(message = "转正日期为必填") @Size(max = 20, message = "转正日期过长") String formalDate,
        @Size(max = 500, message = "转正备注过长") String note,
        @NotEmpty(message = "审批链为必填") List<String> approverUserIds) {
}
