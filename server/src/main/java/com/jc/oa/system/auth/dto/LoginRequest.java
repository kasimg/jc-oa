package com.jc.oa.system.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 登录入参 (BR-SYS-2: 账号+密码) */
public record LoginRequest(
        @NotBlank(message = "请输入用户名") String username,
        @NotBlank(message = "请输入密码") String password) {
}
