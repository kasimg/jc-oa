package com.jc.oa.asset.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.asset.AssetConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/asset/self 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; 照 {@link AssetItemsReadResult} 形状)。
 * 行 = {@link AssetItemView} 台账行包 (不新建 DTO 行类型), 行裁在 service 按会话人姓名 (scope=all 无 mask)。
 * 挂 @PolicyKey 声明键归属; 壳本身无被裁字段, filter 回调恒放行。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {AssetConstants.KEY_SELF})
public record AssetSelfReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
