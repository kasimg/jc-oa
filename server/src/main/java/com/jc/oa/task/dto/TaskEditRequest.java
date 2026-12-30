package com.jc.oa.task.dto;

import java.util.List;

/**
 * POST /api/task/edit 请求体: 发起人改进自己的进行中任务。
 *
 * <p>能改: 标题/说明/紧急程度/期望完成时间/提醒规则; <b>不能改目标人</b> —— 发错人就撤回重发
 * (用户 2026-10-30 拍板: 改目标人会让已完成记录失去归属, 不留这条暗道)。改期望完成时间时
 * 目标人收「任务改期」站内信, 提醒计划行整组重算。</p>
 *
 * @param id 任务 id
 * @param title 标题 (必填 ≤60)
 * @param description 说明 (选填 ≤1000)
 * @param priority 紧急程度 1 普通 / 2 重要 / 3 紧急
 * @param dueAt 期望完成时间 (传空 = 清掉; 只填日期 = 当天 23:59)
 * @param reminders 提醒规则 (null = 未指定 → 有截止时间时套默认「截止前 1 天」; [] = 不要提醒;
 *                  清掉截止时间却留着规则 → TASK-1020)
 */
public record TaskEditRequest(String id, String title, String description, String priority,
        String dueAt, List<TaskReminderRuleRequest> reminders) {
}
