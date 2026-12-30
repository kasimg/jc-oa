package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 基地经营任务成员加入/退出请求 (POST /api/base-operating/tasks/member; action: 1加入 / 2退出)。
 */
public record BaseOpTaskMemberRequest(
        @NotNull Long taskId,
        @NotNull Long empId,
        @NotNull Integer action,
        String joinDate) {
}
