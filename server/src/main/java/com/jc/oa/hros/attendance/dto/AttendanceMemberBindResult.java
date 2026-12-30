package com.jc.oa.hros.attendance.dto;

import java.util.List;

/**
 * POST /api/attendance/member/bind 回执: 组详情 + 未挂名单 (skipBound=false 恒空列表)。
 */
public record AttendanceMemberBindResult(
        AttendanceGroupDetailView group,
        List<AttendanceMemberSkipView> skipped) {
}
