package com.jc.oa.supplier.dto;

import jakarta.validation.constraints.NotBlank;

/** POST /api/supplier/delete-apply 请求体: 供应商档案编号 (S-xxxx) + 删除原因 (Validator 判必填)。 */
public record SupplierDeleteApplyRequest(
        @NotBlank(message = "供应商 id 为必填") String id,
        String reason) {
}