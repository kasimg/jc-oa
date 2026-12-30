package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** POST /api/personnel/leave/batch 请求体 (原站 batch_leave: emp_ids + 单条离职模型)。 */
public record BatchLeaveRequest(
        @NotEmpty(message = "请选择至少一名员工") List<String> empIds,
        @NotNull(message = "离职类型为必填") Integer leaveType,
        @NotNull(message = "离职原因为必填") Integer leaveReason,
        @Size(max = 200, message = "原因说明过长") String leaveReasonDesc,
        @NotBlank(message = "离职日期为必填") @Size(max = 20, message = "离职日期过长") String leaveDate,
        @Size(max = 500, message = "备注过长") String remark) {
}
