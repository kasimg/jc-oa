package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotNull;

/**
 * POST /api/attendance/leave-type/delete 请求体 (2026-12-23 假种人事维护刀):
 * 仅带码位 (假种码 1~14); 白名单/引用保护/查无闸均在 AttendanceLeaveTypeValidator 与 WriteService。
 */
public record AttendanceLeaveTypeDeleteRequest(
        @NotNull(message = "假种码为必填") Integer code) {
}