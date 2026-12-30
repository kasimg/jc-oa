package com.jc.oa.hros.approval.dto;

/**
 * 流程定义视图 (V163; 刀2 变体体系与发起范围双退役; 审批发起单源化刀去 canApply):
 * def 行 + 树原文 (前端画布契约同形) + defKind (列留库恒 1)。条件维度开关 condDims 已退役
 * (条件维刀), 读口不再回; 发起全员, 树内 initiator 条件只做路由分流, 不再有读侧准入投影。
 */
public record ApprovalFlowDefView(Long id, Integer formType, Integer defKind, String name,
        String tree, Integer dedupMode, Integer emptyNodeMode, Boolean enabled) {
}
