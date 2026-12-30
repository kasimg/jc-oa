package com.jc.oa.hros.attendance.dto;

import java.util.List;

/**
 * 周期计划行视图 (V148; shiftSeq 出班次 id 列表, null 休位折 0)。
 */
public record AttendanceSchedulePlanView(
        Long id,
        Long groupId,
        String groupName,
        String name,
        List<Long> shiftSeq,
        String startDate,
        Boolean enabled) {
}
