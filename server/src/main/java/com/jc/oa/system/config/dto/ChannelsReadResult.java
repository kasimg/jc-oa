package com.jc.oa.system.config.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/channels 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B9a system 四键, 照 B7b/B8b 样板)。
 * 行 = {@link ChannelsRowView} 行包直出 (4 活键, id 零消费死键砍除 —— 前端 ChannelDto 不读 id,
 * 写链 toggle/create 均按名称定位无 id 参与; 聚合/写回读仍为 ChannelView 全量, 两包有意不同不对拍,
 * B5/B8a 同律)。挂 @PolicyKey 声明键归属; hiddenColumns 与聚合 envelope columnAcl 同语义。
 * 壳本身无被裁字段, filter 回调恒放行。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.CHANNELS)
public record ChannelsReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
