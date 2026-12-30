package com.jc.oa.base.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 任务日报提交请求 (POST /api/base/task/daily; V233 单量简化): 一任务一单位只报一条量,
 * 在册成员自填 (reportDate 可空 = 今天), 任务负责人可代改 (empId 指定他人);
 * reportDate 线上形 yyyy-MM-dd 可空 = 今天; 同天重填覆盖; 未结月任意补填。
 */
public record BaseTaskDailyRequest(@NotNull Long taskId, Long empId, String reportDate,
        @NotNull @DecimalMin("0") BigDecimal qty) {
}
