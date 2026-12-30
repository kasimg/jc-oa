package com.jc.oa.task.dto;

/**
 * 提醒规则入参 (下发/编辑共用): 位置 + 数量 + 单位, 三个都是表单字符串。
 *
 * <p>不在 DTO 挂 Bean Validation (免 COMMON-0001 抢文案); 位置/数量/单位的值域由
 * TaskFactory 解析, 越界抛 TASK-1014。</p>
 *
 * @param position 位置 1 截止前 / 2 截止后
 * @param value 偏移数量 (1~9999)
 * @param unit 单位 1 分钟 / 2 小时 / 3 天
 */
public record TaskReminderRuleRequest(String position, String value, String unit) {
}
