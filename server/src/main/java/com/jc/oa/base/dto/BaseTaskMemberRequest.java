package com.jc.oa.base.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 任务成员绑/解请求 (POST /api/base/task/member; action 1 = 绑定 (joinDate 可空 = 今天, 线上形 yyyy-MM-dd) /
 * 2 = 退出 (quit_date = 今天))。同任务一行: 退出后再加入 = 恢复行 (join_date 改新日)。
 */
public record BaseTaskMemberRequest(@NotNull Long taskId, @NotNull Long empId,
        @NotNull Integer action, String joinDate) {
}
