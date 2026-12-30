package com.jc.oa.hros.attendance.dto;

import java.math.BigDecimal;

/**
 * 月报全假种聚合单行 (V254 leave_breakdown 元素): type = AttendanceLeaveTypeEnum.code,
 * days 走半天 0.5/整天 1 口径 (与月报 leaveDays 同源); 事假按 minutes 出小时, 其余假种按 days 出天
 * (假种词面以 hros_leave_type 字典为准, typeText 为枚举兜底)。
 */
public record AttendanceLeaveBreakdownView(Integer type, String typeText, Integer minutes,
        BigDecimal days) {
}
