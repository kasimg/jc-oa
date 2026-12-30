package com.jc.oa.demand.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.demand.DemandConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/demand/detail 响应壳: {rows, hiddenColumns}。
 *
 * <p>单行包装照项目域详情先例: rows = [DemandDetailView] 单元素数组, 前端列表/详情
 * 解析零新契约; 不可见/不存在统一拒 (服务内当事人闸 + ReadGate 双保险)。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {DemandConstants.READ_KEY_DETAIL})
public record DemandDetailReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}