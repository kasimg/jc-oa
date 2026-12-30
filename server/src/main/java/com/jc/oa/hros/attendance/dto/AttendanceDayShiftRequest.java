package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/day-shift/set 请求体 (刀 E 排班层单日设班/清班)。
 * shiftId 空 = 清班; source 请求词面 (manual/approval) 由 Facade 折排班行来源,
 * HTTP 口恒 manual —— 审批回写走 Facade 直调不经本端点 (分流表见 Facade javadoc)。
 */
public record AttendanceDayShiftRequest(
        @NotBlank(message = "员工为必填") @Size(max = 20, message = "员工 id 过长")
        String employeeId,
        @NotBlank(message = "日期为必填") @Size(max = 10, message = "日期格式过长")
        String date,
        @Size(max = 20, message = "班次 id 过长")
        String shiftId) {
}
