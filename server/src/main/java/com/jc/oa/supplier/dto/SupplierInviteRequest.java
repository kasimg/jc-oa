package com.jc.oa.supplier.dto;

import jakarta.validation.constraints.NotBlank;

/** 邀约建号请求 (契约 §2 /invite): 只填名称, 查重后建档+发一次性 token。 */
public record SupplierInviteRequest(@NotBlank String name) {
}
