package com.jc.oa.supplier.dto;

import jakarta.validation.constraints.NotBlank;

/** 门户登录请求 (契约 §2 /api/portal/login): 账号 s00xx + 密码, 会话 Cookie。 */
public record PortalLoginRequest(@NotBlank String account, @NotBlank String password) {
}
