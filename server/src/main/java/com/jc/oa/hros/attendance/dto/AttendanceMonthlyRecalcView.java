package com.jc.oa.hros.attendance.dto;

import java.util.List;

/**
 * 月重算回显 (单人/组维度共用): employeeCount = 参与重算员工数;
 * rows = 实际生成/更新的月行 (该员工当月无日结行 → 旧月行已清、不出现在 rows,
 * 对齐日结「非工作日清行不计」口径)。
 */
public record AttendanceMonthlyRecalcView(
        int employeeCount,
        List<AttendanceMonthlyView> rows) {
}
