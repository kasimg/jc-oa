package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * 基地经营任务新建/编辑请求 (POST /api/base-operating/tasks/save)。
 */
public record BaseOpTaskSaveRequest(
        Long id,
        @NotBlank @Size(max = 50) String projectCode,
        @NotNull Long baseId,
        Long pricingDetailId,
        @Size(max = 100) String title,
        @DecimalMin("0") BigDecimal estQty,
        Boolean calcPerf,
        Long leaderEmpId,
        @Size(max = 500) String remark) {
}
