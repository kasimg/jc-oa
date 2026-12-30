package com.jc.oa.demand.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.demand.DemandConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/demand 响应壳: {rows, hiddenColumns}。
 *
 * <p>rows = {@code PageView<DemandView>} (total/page/size/rows 四键, PageSupport 夹取);
 * hiddenColumns 与聚合 envelope columnAcl 同语义 (本域无隐藏列, 恒空 Map)。供应商基线
 * 整键不发 (policy denyBases), rows 出壳为 null。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {DemandConstants.READ_KEY})
public record DemandsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}