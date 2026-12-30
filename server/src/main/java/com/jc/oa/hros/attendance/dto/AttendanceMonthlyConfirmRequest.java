package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/monthly/confirm|cancel-confirm 请求体 (管理端确认/取消某人某月月考勤)。
 * 员工 id 字符串全局口径 (非数字折「查无」ATT-1010); year/month 写侧严闸 (ATT-1035/ATT-1036);
 * 确认要求该员工当月已有月汇总行 (无行 ATT-1037, 先重算月报)。自助确认走 /self/monthly/confirm
 * (身份由会话反查, 不吃本请求体的 employeeId)。
 */
public record AttendanceMonthlyConfirmRequest(
        @NotBlank(message = "员工 id 为必填") @Size(max = 20, message = "员工 id 过长")
        String employeeId,
        @NotBlank(message = "年份为必填") @Size(max = 4, message = "年份过长") String year,
        @NotBlank(message = "月份为必填") @Size(max = 2, message = "月份过长") String month) {
}
