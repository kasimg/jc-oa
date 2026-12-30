package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/schedule/set 请求体 (手动排班/清班, V148 刀4)。
 * employeeId + 单日 or 日期区间 (startDate/end_date 缺省=单日); shiftId 空 = 清班
 * (软删该日排班); 组 = 员工现挂组 (排班制闸 ATT-1077)。
 */
public record AttendanceScheduleSetRequest(
        @NotBlank(message = "员工为必填") @Size(max = 20, message = "员工 id 过长")
        String employeeId,
        @NotBlank(message = "日期为必填") @Size(max = 10, message = "日期格式过长")
        String startDate,
        @Size(max = 10, message = "日期格式过长") String endDate,
        @Size(max = 20, message = "班次 id 过长") String shiftId) {
}
