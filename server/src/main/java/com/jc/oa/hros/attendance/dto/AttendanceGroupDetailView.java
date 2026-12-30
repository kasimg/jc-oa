package com.jc.oa.hros.attendance.dto;

import java.util.List;

/** 考勤组详情 = 组行 + 在册成员 (成员姓名经 AttendanceEmployeeRefMapper 维表拼列, 缺失折空串)。 */
public record AttendanceGroupDetailView(
        AttendanceGroupView group,
        List<AttendanceMemberView> members) {
}
