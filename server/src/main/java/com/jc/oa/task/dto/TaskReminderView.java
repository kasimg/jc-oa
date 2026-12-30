package com.jc.oa.task.dto;

/**
 * 提醒规则行 (任务详情抽屉里「提醒」小节, 一条 = 一个计划行)。
 *
 * @param position 位置码 1 截止前 / 2 截止后
 * @param positionText 位置文案 (截止前/截止后)
 * @param offsetValue 偏移数量
 * @param offsetUnit 单位码 1 分钟 / 2 小时 / 3 天
 * @param offsetUnitText 单位文案
 * @param text 合成展示文案 (如「截止前 1 天」), 前端不再自己拼
 * @param fireAt 计划发出时刻 (yyyy-MM-dd HH:mm)
 * @param sent 是否已发出/已作废 (已发过的计划行留痕展示)
 */
public record TaskReminderView(
        Integer position,
        String positionText,
        Integer offsetValue,
        Integer offsetUnit,
        String offsetUnitText,
        String text,
        String fireAt,
        Boolean sent) {
}
