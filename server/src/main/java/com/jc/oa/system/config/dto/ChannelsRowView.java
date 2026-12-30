package com.jc.oa.system.config.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;

/**
 * 渠道行包出参 (GET /api/channels 读端点行, B9a 行/详情拆分): 4 活键直发 ——
 * name/type/note/enabled 全被前端消费 (ChannelDto 四键), id 为零消费死键砍除
 * (前端全仓不读; 写链 toggle/create 按名称定位, id 不参与任何写链, 砍键不清库)。
 * 聚合/写回读仍为 {@link ChannelView} 全量 (5 键), 两包有意不同不对拍 (B5/B8a 同律)。
 * 字典/配置面无敏感格 (Q-C 零落点、无跨域显示键), 零 @Masked 新挂 (B7b 同律如实报)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.CHANNELS)
public record ChannelsRowView(String name, String type, String note, Boolean enabled) {
}
