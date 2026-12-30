package com.jc.oa.hros.attendance.dto;

import java.util.List;

/**
 * 日结重算回显 (单人/组维度共用): employeeCount×dayCount = 实际重算的员工数与生成行数
 * (非工作日清行不计, 未来日跳过不计)。rows 全量回显 (区间上限 92 天 × 组规模, 演示量级)。
 */
public record AttendanceRecalcView(
        int employeeCount,
        int dayCount,
        List<AttendanceDailyView> rows) {
}
