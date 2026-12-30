package com.jc.oa.demand.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.demand.DemandConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/demand/stats 响应壳: {rows, hiddenColumns}。
 *
 * <p>rows = 单个 {@link DemandStatsView} (照合同概况 stats 先例, 统计不是行集);
 * hiddenColumns 本域恒空 Map; 供应商基线整键不发 (policy denyBases), rows 出壳为 null。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {DemandConstants.READ_KEY_STATS})
public record DemandStatsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}