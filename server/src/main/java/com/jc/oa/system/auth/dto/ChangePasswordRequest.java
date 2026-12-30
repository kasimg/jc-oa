package com.jc.oa.system.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 改密入参 (本人改密: 原密码 + 新密码; 规则校验在 service, §11.5) */
public record ChangePasswordRequest(
        @NotBlank(message = "请输入原密码") String oldPassword,
        @NotBlank(message = "请输入新密码") String newPassword) {
}
