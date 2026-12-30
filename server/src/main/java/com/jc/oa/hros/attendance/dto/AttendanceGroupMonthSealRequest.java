package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/monthly/seal 请求体 (V292 整组封账, 方案 v2 第二刀 D10/D11):
 * 按「考勤组×月」一次封全组。group id 字符串全局口径 (非数字折考勤组查无 ATT-1001);
 * year/month 写侧严闸 (ATT-1035/ATT-1036); 只封已结束自然月 (ATT-1094)。
 */
public record AttendanceGroupMonthSealRequest(
        @NotBlank(message = "考勤组 id 为必填") @Size(max = 20, message = "考勤组 id 过长")
        String groupId,
        @NotBlank(message = "年份为必填") @Size(max = 4, message = "年份过长") String year,
        @NotBlank(message = "月份为必填") @Size(max = 2, message = "月份过长") String month) {
}