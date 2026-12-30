package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 基地经营任务结束请求 (POST /api/base-operating/tasks/close; status: 2 已完成 / 3 已终止)。
 */
public record BaseOpTaskCloseRequest(
        @NotNull Long taskId,
        @NotNull Integer status) {
}
