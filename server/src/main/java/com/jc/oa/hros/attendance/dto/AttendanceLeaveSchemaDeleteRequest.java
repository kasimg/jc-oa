package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/attendance/leave-schema/delete 请求体 (V348): 仅带方案 id;
 * 查无闸 SCHEMA_NOT_FOUND; 非年假方案删除前冲回未使用余额。
 */
public record AttendanceLeaveSchemaDeleteRequest(
        @NotBlank(message = "方案 id 为必填") String id) {
}