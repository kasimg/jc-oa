package com.jc.oa.supplier.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 变更申请审批请求 (契约 §2 /change-review): action ∈ confirm|reject。
 *
 * <p>{@code reason} 只在 reject 时有意义 (SRC 那句「驳回要写明原因，让供应商知道该改什么」),
 * confirm 分支忽略。可空是因为 Bean Validation 分不出「哪个 action 下必填」,
 * 校验落在 {@link com.jc.oa.supplier.service.SupplierChangeService#review}。</p>
 */
public record SupplierReviewRequest(@NotBlank String id, @NotBlank String req,
        @NotBlank String action, String reason) {
}
