package com.jc.oa.system.config.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/dictTypes 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B9a system 四键, 照 B7b/B8b 样板)。
 * 行 = {@link DictTypeView} 直发 (code/name 2 键全活零可砍: 前端 applyDictTypes 两个键都读 ——
 * code 查重补行、name 中文名补齐)。挂 @PolicyKey 声明键归属; hiddenColumns 与聚合 envelope
 * columnAcl 同语义。壳本身无被裁字段, filter 回调恒放行。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.DICT_TYPES)
public record DictTypesReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
