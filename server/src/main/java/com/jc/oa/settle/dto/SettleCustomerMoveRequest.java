package com.jc.oa.settle.dto;

/**
 * POST /api/settle/customer-move-month 请求体: 独立「调整归属月」迁至未录入月。
 * - project: 项目编号; recordId: 原客户结算记录 id; version: 乐观锁版本 (过期 STL-0071);
 * - month / attributionMonth: 目标归属月 YYYY-MM (不得晚于当月, 不得已有有效记录 STL-0063);
 * - reason: 迁月原因必填 (STL-0054); 只改归属月, 保留原实际期间/明细/说明/创建信息及发票关系.
 */
public record SettleCustomerMoveRequest(String project, Long recordId, String month,
        String attributionMonth, String reason, Integer version) {
}
