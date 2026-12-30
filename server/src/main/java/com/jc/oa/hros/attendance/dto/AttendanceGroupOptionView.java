package com.jc.oa.hros.attendance.dto;

/**
 * 考勤组候选行 (2026-11-07 数据源单源刀): 全站考勤组下拉唯一数据源
 * GET /api/attendance/groups/options 的窄投影 —— id/名称/组类型/启用位/组员数,
 * 不带班次快照与圈定范围 (排班计划弹窗的「N 人」词面要 memberCount)。
 */
public record AttendanceGroupOptionView(
        Long id,
        String name,
        Integer attendanceType,
        String attendanceTypeText,
        Boolean enabled,
        long memberCount,
        Long baseId) {
}
