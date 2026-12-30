package com.jc.oa.system.config.dto;

/**
 * 渠道行 (bootstrap channels 与写端点回灌同一形状)。
 * 抓包 channels 行只有 {name,type,note,state,_v}; 本仓以 V31 列名输出 enabled 布尔、不输出 _v,
 * 并额外给出 id (见 docs/api-contracts/system.md §1.2)。
 */
public record ChannelView(Long id, String name, String type, String note, Boolean enabled) {
}
