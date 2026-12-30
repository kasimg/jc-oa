package com.jc.oa.hros.approval.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 路由规则行视图 (V145; 列表/写端点回显共用 —— 住 dto/ 满足分层: dto 不依赖 mapping)。
 * 条件三族 + 节点链 JSON 原文 (前端解析展示); leaveTypes/deptIds 出数值列表。
 */
public record ApprovalRouteView(
        Long id,
        Integer formType,
        String formTypeText,
        String name,
        Integer priority,
        List<Long> deptIds,
        Integer durationOp,
        BigDecimal durationHours,
        BigDecimal durationHours2,
        List<Integer> leaveTypes,
        Integer amountOp,
        BigDecimal amount,
        BigDecimal amount2,
        Integer dedupMode,
        Integer emptyNodeMode,
        String nodes,
        Boolean isDefault,
        Boolean enabled,
        String createdAt) {
}
