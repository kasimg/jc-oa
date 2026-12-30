package com.jc.oa.hros.attendance.dto;

import java.util.List;

/**
 * 假期余额全量行出参 (分页不做〔自研定案: 员工×假种×年度 演示量级, 照 approval counts
 * 全量档口径〕; 筛选 year/employeeId/departmentId 非法折「未筛选」同读侧纪律)。
 */
public record AttendanceLeaveBalancesView(List<AttendanceLeaveBalanceView> rows) {
}
