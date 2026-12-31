package com.jc.oa.reim.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.reim.ReimConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/reimTabs 响应壳 (ADR 0027 工单 04): {rows, hiddenColumns};
 * 行 = ReimbursementsRowView (同 /api/reimbursements), 按签在服务内判点并裁行;
 * hiddenColumns 沿用 reimbursements 口径 (ReadGate 键映射)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {ReimConstants.KEY_REIM_TABS})
public record ReimTabsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
