package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/monthly/recalc 请求体 (单人月重算)。
 * 员工 id 字符串全局口径 (非数字折「查无」ATT-1010); year/month 写侧严闸
 * (ATT-1035/ATT-1036, 与读报表筛选的「非法折未筛选」不同轨)。
 * 未来月允许重算 = 按现有日结行聚合并清旧行 (日结引擎对未来日跳过, 无行则月行缺〔自研定案〕)。
 * overrideAdjust (月报增强刀 B): 该月存在人事改判时默认拒 (ATT-1102, 防无声冲销人工终值);
 * 用户看清提示后带 true 重发才覆盖。
 */
public record AttendanceMonthlyRecalcRequest(
        @NotBlank(message = "员工 id 为必填") @Size(max = 20, message = "员工 id 过长")
        String employeeId,
        @NotBlank(message = "年份为必填") @Size(max = 4, message = "年份过长") String year,
        @NotBlank(message = "月份为必填") @Size(max = 2, message = "月份过长") String month,
        Boolean overrideAdjust) {
}
