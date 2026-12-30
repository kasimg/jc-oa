package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * 新增/编辑基地项目绩效规则请求体 (V465 ticket 08).
 */
public record BasePerfRuleSaveRequest(
        String id,
        @NotNull(message = "执行计价明细为必填") Long pricingDetailId,
        @NotBlank(message = "核算周期为必填") String cycleType,
        @NotNull(message = "保底量为必填") BigDecimal floorQty,
        @NotNull(message = "基础绩效为必填") BigDecimal basePerf,
        @NotNull(message = "超额单价为必填") BigDecimal overUnitPrice,
        @Size(max = 500, message = "变更说明过长") String reason) {
}
