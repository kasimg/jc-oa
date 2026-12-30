package com.jc.oa.hros.adminass.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/adminasset/asset/receive 请求体 (领用: 闲置 → 在用 + 挂领用员工)。
 * employeeId 不加 @NotBlank —— 空值走业务码 ADM-1007 (领用必须指定员工), 不落契约 400。
 */
public record AdminAssetReceiveRequest(
        @NotBlank(message = "id 为必填") @Size(max = 20, message = "id 过长") String id,
        @Size(max = 20, message = "员工 id 过长") String employeeId) {
}
