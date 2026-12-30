package com.jc.oa.system.config.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/config 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B9a system 四键, 照 B7b/B8b 样板)。
 * 复合键非行集: rows 装 {@link com.jc.oa.system.config.service.ConfigService#snapshot()} 的
 * sys_config 全表 key→value 单对象 (值恒字符串), 壳形不破例 (costHook 先例)。行包拆分不适用
 * (Map 键=运维参数名, 非前端行; 前端现仅读 settle.expected_day, 余键为 sys_config 全表快照运维面)。
 * 挂 @PolicyKey 声明键归属; hiddenColumns 与聚合 envelope columnAcl 同语义。
 * 壳本身无被裁字段, filter 回调恒放行。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.CONFIG)
public record ConfigReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
