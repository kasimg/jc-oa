package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/personnel/transfer/apply 请求体 (发起异动: 建待生效异动单)。
 * newDepartmentId / newPositionId 至少给一个 (PER-1041); 员工至多一张待生效单 (PER-1042)。
 */
public record TransferApplyRequest(
        @NotBlank(message = "员工 id 为必填") String employeeId,
        @NotNull(message = "异动类型为必填") Integer taskType,
        String newDepartmentId,
        String newPositionId,
        @NotBlank(message = "生效日期为必填") @Size(max = 20, message = "生效日期过长") String effectiveDate,
        @Size(max = 200, message = "异动原因过长") String changeReason,
        /** P2 审批发起 (可空 = 直办): true 时同事务建调岗审批单并回写 approval_form_id */
        Boolean submitApproval,
        /** 审批链 (sys_user id 有序表, ≤10; 提交审批时必填, 空/非法折 APR-1010/1011) */
        List<String> approverUserIds) {
}
