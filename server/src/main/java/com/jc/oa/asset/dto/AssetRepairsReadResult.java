package com.jc.oa.asset.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.asset.AssetConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/assetRepairs 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B8a 资产四键, 照 B7a/B7b 样板)。
 * 行 = AssetRepairView record 直发 (无 @Masked 格; id=Long 全局 mapper 转 string, 与聚合 toMap 桥 number 有意差异不对拍)。
 * 挂 @PolicyKey 声明键归属; hiddenColumns 与聚合 envelope columnAcl 同语义。壳本身无被裁字段,
 * filter 回调恒放行。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = AssetConstants.KEY_ASSET_REPAIRS)
public record AssetRepairsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
