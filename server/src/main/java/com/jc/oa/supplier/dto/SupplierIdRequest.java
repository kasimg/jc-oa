package com.jc.oa.supplier.dto;

import jakarta.validation.constraints.NotBlank;

/** 供应商定位请求 (契约 §2 /resend-invite 与 /toggle): id = 档案编号 S-00xx。 */
public record SupplierIdRequest(@NotBlank String id) {
}
