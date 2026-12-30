package com.jc.oa.base.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 任务换负责人请求 (POST /api/base/task/leader)。
 */
public record BaseTaskLeaderRequest(@NotNull Long id, @NotNull Long leaderEmpId) {
}
