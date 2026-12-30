package com.jc.oa.hros.attendance.dto;

/**
 * POST /api/attendance/simulate/cleanup 响应视图 (V218): 逻辑删掉的 source=7 模拟卡张数 +
 * 受影响员工数 (每员工按其模拟卡归属日 min~max 区间重算日结/月报)。
 */
public record AttendanceSimulateCleanupView(int punchCount, int employeeCount) {
}
