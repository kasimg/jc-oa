package com.jc.oa.msg.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/messages 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B8b 消息键, 照 B7a/B7b 样板)。
 * 行 = {@link MsgRowView} record 直发 (9 键契约形状, 无 @Masked 格零登记, id Long 全局 mapper
 * 转 string; 聚合期数字 id 已于 B9b 退役, 不再存在并行形状)。挂 @PolicyKey 声明键归属;
 * hiddenColumns 与聚合 envelope columnAcl 同语义。壳本身无被裁字段, filter 回调恒放行。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.MESSAGES)
public record MsgReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
