package com.jc.oa.supplier.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/suppliers 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B8b 供应商键, 照 B7a/B7b 样板)。
 * 行 = {@link SupplierRowView} 注解 View 直出, 与聚合 contributor 同对象树 (行 40 键详情 View 全量:
 * 供应商页列表/详情/12 页签共用同一聚合行, 且 save/toggle 等写端点回显整行重注 = 整单覆盖语义,
 * 砍键即写后清库, Q-6 勘察零可砍合法)。挂 @PolicyKey 声明键归属; hiddenColumns 与聚合 envelope
 * columnAcl 同语义。壳本身无被裁字段, filter 回调恒放行。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.SUPPLIERS)
public record SuppliersReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
