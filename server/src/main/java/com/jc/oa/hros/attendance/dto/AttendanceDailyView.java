package com.jc.oa.hros.attendance.dto;

/**
 * 日汇总行视图 (分页/单人明细/重算回显共用; 员工/组名由调用方维表拼列带入, 缺失折空串)。
 * V199 网格列: shiftMinutes 当日班次全天 min / leaveMinutes 请假 min / leaveType 假种快照 /
 * overtimeMinutes 入账加班 min / tripMinutes 公差 min (月报网格人×日格数据面);
 * gridMark = 月报日格文案 (判定单源 AttendanceMonthlyGridSupport, 单人月明细与 xlsx 导出同文案)。
 */
public record AttendanceDailyView(
        Long id,
        Long employeeId,
        String employeeName,
        String workDate,
        Long groupId,
        String groupName,
        Integer status,
        String statusText,
        Integer lateMinutes,
        Integer earlyMinutes,
        String firstPunchAt,
        String lastPunchAt,
        Long leaveFormId,
        Integer leavePortion,
        Integer shiftMinutes,
        Integer leaveMinutes,
        Integer leaveType,
        Integer overtimeMinutes,
        Integer tripMinutes,
        String gridMark) {
}
