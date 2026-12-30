package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 账号基地访问范围保存请求（POST /api/base-operating/user-scope）。
 */
public record BaseUserScopeSaveRequest(@NotNull Long userId, @NotBlank String scopeMode,
        List<Long> baseIds) {
}
