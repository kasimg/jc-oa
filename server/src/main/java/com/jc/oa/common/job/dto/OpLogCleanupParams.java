package com.jc.oa.common.job.dto;

/**
 * 操作日志清理任务参数 (sys_job.params jsonb 形状单源)。
 * 字段名即 jsonb 键名: {@code {"retainDays":180}} → 本 record (参数解析单测钉住)。
 * 缺省 180 由 Handler 兜底 (<=0 视为非法, 走默认)。
 */
public record OpLogCleanupParams(int retainDays) {
}
