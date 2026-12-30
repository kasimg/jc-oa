package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/personnel/leave/apply 请求体 (发起离职: 员工 1/2 → 3, 建离职单)。
 * 申请日期 = 服务端当天 (操作人/日期禁前端传);
 * leaveDate = 最后工作日, 允许未来日期 (探测: 未来日期挂「待离职」等日期到达)。
 * 刀⑤ D31: 原因类别可空 (本人发起的审批回写不记类别, 文字进 leaveReasonDesc);
 * 人事被动入口由 controller/validator 另行要求类别必填。
 */
public record LeaveApplyRequest(
        @NotBlank(message = "员工 id 为必填") String employeeId,
        @NotNull(message = "离职类型为必填") Integer leaveType,
        Integer leaveReason,
        @Size(max = 200, message = "原因说明过长") String leaveReasonDesc,
        @NotBlank(message = "离职日期为必填") @Size(max = 20, message = "离职日期过长") String leaveDate,
        @Size(max = 500, message = "备注过长") String remark,
        /** P2 审批发起 (可空 = 直办): true 时同事务建离职审批单并回写 approval_form_id */
        Boolean submitApproval,
        /** 审批链 (sys_user id 有序表, ≤10; 提交审批时必填, 空/非法折 APR-1010/1011) */
        List<String> approverUserIds) {
}
