package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/schedule-plan/save 请求体 (周期计划 upsert, V148 刀4)。
 * groupId 须排班制组 (ATT-1077); shiftSeq JSON 字符串 [shiftId×7] (周一起, null=休,
 * 7 位闸 ATT-1076); start_date 生效起始日 (取其所在周一起铺)。
 */
public record AttendanceSchedulePlanSaveRequest(
        String id,
        @NotBlank(message = "考勤组为必填") @Size(max = 20, message = "考勤组 id 过长")
        String groupId,
        @NotBlank(message = "计划名为必填") @Size(max = 100, message = "计划名过长")
        String name,
        @NotBlank(message = "周循环序列为必填") @Size(max = 500, message = "序列配置过长")
        String shiftSeq,
        @NotNull(message = "生效日期为必填") @Size(max = 10, message = "日期格式过长")
        String startDate,
        Boolean enabled) {
}
