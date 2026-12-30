package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 基地经营任务换负责人请求 (POST /api/base-operating/tasks/leader)。
 */
public record BaseOpTaskLeaderRequest(
        @NotNull Long taskId,
        @NotNull Long leaderEmpId) {
}
