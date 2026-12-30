package com.jc.oa.task.dto;

/**
 * POST /api/task/retract 请求体: 发起人撤回。两选一 —— 单条 (id) 或整批 (batchNo)。
 *
 * <p>只能撤<b>进行中</b>的任务 (已完成的不可撤回); 整批撤回只撤该批次里我发起的进行中行,
 * 已完成的行原地保留 (回执里带全部受影响行的最新状态)。</p>
 *
 * @param id 单条任务 id (与 batchNo 二选一)
 * @param batchNo 批号 (整批撤回; 列表折叠头「撤回这一批」用)
 * @param reason 撤回原因 (选填 ≤200)
 */
public record TaskRetractRequest(String id, String batchNo, String reason) {
}
