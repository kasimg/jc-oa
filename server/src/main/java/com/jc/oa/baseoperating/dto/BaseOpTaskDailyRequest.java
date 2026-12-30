package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 基地经营任务日报代录/修正请求 (POST /api/base-operating/tasks/daily)。
 */
public record BaseOpTaskDailyRequest(
        @NotNull Long taskId,
        @NotNull Long empId,
        String reportDate,
        @NotNull @DecimalMin("0") BigDecimal qty) {
}
