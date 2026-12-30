package com.jc.oa.task.dto;

import java.util.List;

/**
 * POST /api/task/dispatch 请求体: 一次下发 = 每人一份独立任务 (共用一个 batch_no)。
 *
 * <p>发起人不在 body 内, 一律从会话取。自记任务 = assigneeIds 只填自己一个。</p>
 *
 * @param title 标题 (必填 ≤60)
 * @param description 说明 (选填 ≤1000)
 * @param priority 紧急程度 1 普通 / 2 重要 / 3 紧急 (空/非法按普通)
 * @param dueAt 期望完成时间 (选填; 只填日期 = 当天 23:59; 允许过去时间 = 补录)
 * @param assigneeIds 目标人 sys_user.id 列表 (去重; 1~200 人; 停用/不存在即整单拒)
 * @param reminders 提醒规则 (null = 未指定 → 有截止时间时套默认「截止前 1 天」;
 *                  [] = 明确不要提醒; 截止时间为空却给了规则 → TASK-1020, 提醒没有锚点不静默丢)
 */
public record TaskDispatchRequest(String title, String description, String priority, String dueAt,
        List<String> assigneeIds, List<TaskReminderRuleRequest> reminders) {
}
