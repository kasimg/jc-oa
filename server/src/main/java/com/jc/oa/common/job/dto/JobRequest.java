package com.jc.oa.common.job.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 定时任务管理面入参 (2026-11-14 定时任务刀)。
 * 编辑: cron / enabled / params 三者独立更新, 前端只传改了的字段, null = 不改。
 */
public final class JobRequest {

    private JobRequest() {
    }

    /** 编辑任务 (带 id 的扁平体, 照 sysadmin 域 user-update 形) */
    public record UpdateRequest(@NotNull Long id, String cron, Boolean enabled, String params) {
    }

    /** 立即执行 */
    public record Run(@NotNull Long id) {
    }

    /** 服务层编辑载荷 (id 已由 controller 拆出) */
    public record Update(String cron, Boolean enabled, String params) {
    }
}
