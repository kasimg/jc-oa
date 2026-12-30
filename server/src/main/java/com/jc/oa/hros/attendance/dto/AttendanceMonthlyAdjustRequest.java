package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * POST /api/attendance/monthly/adjust 请求体 (V202 G8/E2 人事改判: 改月报一列计数并留痕)。
 * field 可改列 (lateCount/lateMinutes/earlyCount/earlyMinutes/missCardCount/absentDays/attendDays/shouldDays,
 * ATT-1085); value 非负整数, attendDays 允许非负数且最多 3 位小数 (ATT-1087); remark 理由必填
 * (ATT-1086)。仅员工当前考勤组未封账月可改判 (V292 组封账月先解封, ATT-1082); 改判后月报行
 * 即为人工终值, 重算会覆盖 —— 改判应在封账前最后一步。
 */
public record AttendanceMonthlyAdjustRequest(
        @NotBlank(message = "员工 id 为必填") @Size(max = 20, message = "员工 id 过长")
        String employeeId,
        @NotBlank(message = "年份为必填") @Size(max = 4, message = "年份过长") String year,
        @NotBlank(message = "月份为必填") @Size(max = 2, message = "月份过长") String month,
        @NotBlank(message = "改判列为必填") @Size(max = 40, message = "改判列名过长") String field,
        @NotNull(message = "改判值为必填") BigDecimal value,
        @NotBlank(message = "改判理由为必填") @Size(max = 200, message = "理由过长") String remark) {
}
