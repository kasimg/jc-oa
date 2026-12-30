package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/self/monthly/confirm 请求体 (门户自助确认「自己」的某月月考勤)。
 * 只有年/月两字段 —— 员工 id 不出现在请求体, 身份由服务端从会话 sys_user_id 反查
 * (照自助打卡 AttendanceSelfPunchRequest 身份闸手法, 反查不到 ATT-1040; year/month 严闸 ATT-1035/1036)。
 * 取消确认限管理端 (attendance.monthly.cancel), 自助面不提供。
 */
public record AttendanceSelfMonthlyConfirmRequest(
        @NotBlank(message = "年份为必填") @Size(max = 4, message = "年份过长") String year,
        @NotBlank(message = "月份为必填") @Size(max = 2, message = "月份过长") String month) {
}
