package com.jc.oa.base.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 任务完成/终止请求 (POST /api/base/task/close; status 2 已完成 / 3 已终止)。
 */
public record BaseTaskCloseRequest(@NotNull Long id, @NotNull Integer status) {
}
