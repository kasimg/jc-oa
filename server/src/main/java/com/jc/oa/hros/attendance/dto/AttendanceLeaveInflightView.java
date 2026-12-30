package com.jc.oa.hros.attendance.dto;

import java.math.BigDecimal;

/**
 * 假期在途占用视图 (刀B B3, GET /api/attendance/self/leave-balance 壳内 inflight 列):
 * 审批中 (status=1) 请假单按假种聚合 (统一精算口, 与发起预检同源); 调休出 minutes,
 * 其余假种出 days (另一侧 null); 无在途的假种不出行。
 */
public record AttendanceLeaveInflightView(
        Integer leaveType,
        BigDecimal days,
        Integer minutes) {
}
