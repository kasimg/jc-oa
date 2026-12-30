package com.jc.oa.hros.attendance.dto;

import java.util.List;

/**
 * 人×日考勤矩阵行 (刀 E): 行 = 在职员工 (数据范围裁剪后), days = 当月逐日格。
 * locked = 该员工该月已确认/封账 (前端全格锁灰); attendanceType 判排班制组 (2 = 格内班次
 * 徽标可点换班, 固定班 1 = 无徽标)。格内 status/shiftId/shiftName 为引擎派生现值,
 * adjustValue 非空 = 该格有调整贴片 (▲ 标记, 值染警示)。
 */
public record AttendanceMatrixRowView(Long employeeId, String empName, Long groupId,
        String groupName, Integer attendanceType, boolean locked,
        List<AttendanceMatrixDayCell> days) {

    /** 单日格: status 空 = 当日无日结行 (非出勤日/未重算); adjustValue 非空 = 有调整贴片 */
    public record AttendanceMatrixDayCell(String date, Integer status, String statusText,
            Integer adjustValue, String adjustValueText, Long shiftId, String shiftName) {
    }
}
