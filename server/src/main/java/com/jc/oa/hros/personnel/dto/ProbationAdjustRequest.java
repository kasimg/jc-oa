package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * POST /api/personnel/employee/probation-adjust 请求体 (调整转正日期: 改试用期月数重算应转正日)。
 * 仅试用期员工可调 (1 试用); 转正管理列表行内动作, 形态照目标站 p19。
 */
public record ProbationAdjustRequest(
        @NotBlank(message = "id 为必填") String id,
        @NotNull(message = "试用期月数为必填") Integer probationMonths) {
}
