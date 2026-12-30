package com.jc.oa.hros.approval.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.approval.ApprovalConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/approval/flowdef 响应壳 (rows = {def: 默认流程行或空对象, approverUserIds/ccUserIds:
 * 发起侧自选追加允许集, 展开后 sys_user id 数组, null = 不限; choiceUserIds: 申请人自选范围
 * 允许集, 同上, null = 不限; needsChoice: 树内是否有申请人自选节点})。V172 前组件名 def
 * 与全仓 rows 口径不一致 (web 读空 = 存量隐性 bug), 本刀随形状扩一并统一; 发起单源化刀
 * 去 canApply (发起全员, 读口不再做准入投影)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ApprovalConstants.KEY_FLOW_DEF})
public record ApprovalFlowDefReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
