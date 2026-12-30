package com.jc.oa.reim.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.reim.ReimConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/reimbursements 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B8b 报销键, 照 B7a/B7b 样板)。
 * 行 = {@link ReimbursementsRowView} 行包直出 (16 活键, projName Q-C 项目显示格 VISIBLE 随行;
 * 聚合/写回读仍为 ReimRowView 详情 View 全量)。挂 @PolicyKey 声明键归属; hiddenColumns 与
 * 聚合 envelope columnAcl 同语义。壳本身无被裁字段, filter 回调恒放行。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ReimConstants.KEY_REIMBURSEMENTS)
public record ReimbursementsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
