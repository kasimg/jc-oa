package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/monthly/unseal 请求体 (V292 整组解封, 方案 v2 第二刀 D13):
 * group id 字符串口径 (非数字折考勤组查无 ATT-1001); 理由必填业务闸 ATT-1086 (Validator 层);
 * 对应考勤组该月计薪已封账时拒 (ATT-1114)。
 */
public record AttendanceGroupMonthUnsealRequest(
        @NotBlank(message = "考勤组 id 为必填") @Size(max = 20, message = "考勤组 id 过长")
        String groupId,
        @NotBlank(message = "年份为必填") @Size(max = 4, message = "年份过长") String year,
        @NotBlank(message = "月份为必填") @Size(max = 2, message = "月份过长") String month,
        @Size(max = 200, message = "理由过长") String remark) {
}