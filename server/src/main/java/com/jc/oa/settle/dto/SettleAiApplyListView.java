package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/** AI 结算申请筛选查询结果壳 (读键 settleApplies 收窄壳, 带 hiddenColumns)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.SETTLE_APPLIES)
public record SettleAiApplyListView(int total, List<SettleAiApplyRowView> rows,
        Map<String, List<String>> hiddenColumns) {
}
