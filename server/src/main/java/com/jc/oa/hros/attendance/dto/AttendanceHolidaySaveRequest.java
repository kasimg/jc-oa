package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/holiday/save 请求体 (新增/编辑节假日, V144 刀1)。
 * id 空 = 新增; holidayDate yyyy-MM-dd 未删行内唯一 (重复新增 ATT-1056, 编辑排除自身);
 * dayType 1休/2班; 演示种子只含休日, 调休班日由本端点维护。
 */
public record AttendanceHolidaySaveRequest(
        String id,
        @NotBlank(message = "日期为必填") @Size(max = 10, message = "日期格式过长")
        String holidayDate,
        @NotNull(message = "类型为必填") @Min(value = 1, message = "类型须为 1 或 2") @Max(value = 2, message = "类型须为 1 或 2") Integer dayType,
        @Size(max = 50, message = "名称过长") String name) {
}
