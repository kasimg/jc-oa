package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/monthly/recalc-group 请求体 (组维度月重算)。
 * 目标 = 组内全部在册成员 (对齐日结 recalc-group「employeeIds 空 = 全组」口径,
 * 本刀不开放组内子集参数 —— 单人档走 /monthly/recalc, 少一个可分叉的入口〔自研定案〕)。
 * overrideAdjust (月报增强刀 B): 组内任一成员该月有改判时整次拒 ATT-1102 (点名到人);
 * 带 true = 全部覆盖 (前端提示后重发)。
 * acknowledgeConfirmed (V292 D15): 组内在册成员有已确认者时默认拒 ATT-1115 (重算会退回未确认并清
 * 确认人/时刻); 前端弹确认后带 true 重发。
 */
public record AttendanceMonthlyGroupRecalcRequest(
        @NotBlank(message = "考勤组 id 为必填") @Size(max = 20, message = "考勤组 id 过长")
        String groupId,
        @NotBlank(message = "年份为必填") @Size(max = 4, message = "年份过长") String year,
        @NotBlank(message = "月份为必填") @Size(max = 2, message = "月份过长") String month,
        Boolean overrideAdjust,
        Boolean acknowledgeConfirmed) {
}
