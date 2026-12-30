package com.jc.oa.supplier.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 门户激活请求 (契约 §2 /api/portal/activate): 一次性 token 自设密码。
 * 不携带 profile —— 2026-10-16 BP2 B 案: 激活纯开号+建会话不建单,
 * 初始填报在资料页首填走 /change-submit (契约 portal.md §5-B1)。
 */
public record PortalActivateRequest(@NotBlank String token,
        @NotBlank @Size(min = 6, message = "密码至少 6 位") String password) {
}
