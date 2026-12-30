package com.jc.oa.hros.org.dto;

import java.util.List;

/**
 * 职级树通道节点 (通道 → 职级平铺; 原站 job_level/tree 是带通道/分组字段的平铺行,
 * 沙箱按通道分组一层便于前端直渲染, 属结构裁量已在控制器注释标明)。
 */
public record JobLevelChannelTreeView(
        Long channelId,
        String channelName,
        boolean isGroup,
        Integer sort,
        List<JobLevelNodeView> levels) {
}
