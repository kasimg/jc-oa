package com.jc.oa.task.dto;

/**
 * POST /api/task/complete 请求体: 目标人标记完成 (终态, 不可撤销)。
 *
 * @param id 任务 id
 * @param note 完成备注 (选填 ≤500; 完成后不可改)
 */
public record TaskCompleteRequest(String id, String note) {
}
