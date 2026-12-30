package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/daily-adjust/set 请求体 (刀 E 状态层日调整)。
 * value 值域 (AttendanceAdjustValueEnum): 1出差/2公出/3免计正常/4缺勤; 请假类不进值域,
 * 未登记码值域闸拒 ATT-1096; reason 理由必填 ATT-1097 (审批回写 = 单据事由)。
 */
public record AttendanceDayAdjustRequest(
        @NotBlank(message = "员工为必填") @Size(max = 20, message = "员工 id 过长")
        String employeeId,
        @NotBlank(message = "日期为必填") @Size(max = 10, message = "日期格式过长")
        String date,
        @NotNull(message = "调整值为必填")
        Integer value,
        @NotBlank(message = "调整理由为必填") @Size(max = 200, message = "调整理由过长")
        String reason) {
}
