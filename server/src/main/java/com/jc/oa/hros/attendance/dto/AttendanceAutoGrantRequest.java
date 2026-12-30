package com.jc.oa.hros.attendance.dto;

import com.jc.oa.hros.attendance.AttendanceConstants;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * POST /api/attendance/leave-schema/auto-grant 请求体 (年假自动配给手动触发, 配给刀①)。
 * year = 配给年度 (读上年度病假与入职数据); 幂等只补缺, 已有流水的员工跳过。
 */
public record AttendanceAutoGrantRequest(
        @NotNull(message = "年度为必填")
        @Min(value = AttendanceConstants.YEAR_MIN, message = "年度超出合法范围")
        @Max(value = AttendanceConstants.YEAR_MAX, message = "年度超出合法范围")
        Integer year) {
}
