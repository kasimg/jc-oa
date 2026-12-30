package com.jc.oa.task.dto;

/**
 * 三张统计卡 (随当前视图 + 关键字; 不随状态筛选): 未完成 / 临期 / 逾期。
 * 临期与逾期互斥 (逾期优先), 与 TaskMapping 的行标同判据。
 */
public record TaskCountsView(long pending, long dueSoon, long overdue) {
}
