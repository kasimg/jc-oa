package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/group/special/save 请求体 (组级特殊日期 新增/编辑, V144 刀1)。
 * groupId + specialDate 未删行内唯一 (ATT-1058); dayType 1无需打卡/2需打卡。
 */
public record AttendanceSpecialDaySaveRequest(
        String id,
        @NotBlank(message = "考勤组为必填") @Size(max = 20, message = "考勤组 id 过长")
        String groupId,
        @NotBlank(message = "日期为必填") @Size(max = 10, message = "日期格式过长")
        String specialDate,
        @NotNull(message = "类型为必填") @Min(value = 1, message = "类型须为 1 或 2") @Max(value = 2, message = "类型须为 1 或 2") Integer dayType) {
}
