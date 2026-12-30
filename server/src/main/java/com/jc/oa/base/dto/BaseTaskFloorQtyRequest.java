package com.jc.oa.base.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 保底量后设请求 (POST /api/base/task/floor-qty; V238 定案 20②)。
 * 保底 = 单日每人、任务级全员统一; 0 = 无保底全量计件; 必填 (显式设 0, 不留「不改」语义
 * —— 改口走本端点, 值域同建任务闸 FLOOR_QTY_BAD)。点结当月已锁定 = 拒 BASE-1040。
 */
public record BaseTaskFloorQtyRequest(@NotNull Long taskId,
        @NotNull @DecimalMin("0") BigDecimal floorQty) {
}
