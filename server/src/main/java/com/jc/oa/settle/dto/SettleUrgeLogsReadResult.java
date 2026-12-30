package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/urgeLogs 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B6 结算域, 照 B5 样板)。
 * 挂 @PolicyKey 声明键归属; hiddenColumns 与原聚合 columnAcl 同语义 (聚合壳已随 B9b 退役,
 * 本端点即唯一读轨)。壳本身无被裁字段, filter 回调恒放行。
 * B9b 复核 (2026-10-18): 行集维持 Map 形不 record 化 —— self 白名单 pm 谓词
 * ({@code ScopeRules.selfNarrowed} 的 URGE_LOGS case) 直取 {@code row.get(KEY_PM)},
 * record 化要动窄化链公共代码 (行自报接口/双轨取值), 与 B5 custMap 直发 record 不同款, 划界理由不变。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.URGE_LOGS})
public record SettleUrgeLogsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
