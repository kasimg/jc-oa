package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/attendance/daily/recalc 请求体 (单人区间日结重算)。
 * id 字符串全局口径 (非数字折「查无」); 日期 yyyy-MM-dd; 区间止日晚于服务端当天按天跳过
 * 不生成 (未来无卡可结〔自研定案〕), 跨度上限 92 天 (同步重算, 异步任务队列复刻排除,
 * ATT-1032)。
 */
public record AttendanceDailyRecalcRequest(
        @NotBlank(message = "员工 id 为必填") @Size(max = 20, message = "员工 id 过长")
        String employeeId,
        @NotBlank(message = "开始日期为必填") @Size(max = 20, message = "开始日期过长")
        String startDate,
        @NotBlank(message = "结束日期为必填") @Size(max = 20, message = "结束日期过长")
        String endDate) {
}
