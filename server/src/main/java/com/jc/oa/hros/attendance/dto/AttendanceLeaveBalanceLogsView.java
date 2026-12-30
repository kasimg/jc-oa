package com.jc.oa.hros.attendance.dto;

import java.util.List;

/** 余额流水列表出参 (V146; 按员工×年度过滤, 分页不做〔自研定案: 演示量级〕)。 */
public record AttendanceLeaveBalanceLogsView(List<AttendanceLeaveBalanceLogView> rows) {
}
