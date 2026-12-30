package com.jc.oa.hros.org.dto;

/** 职级分组行视图 (通道名由查询侧反查拼入)。 */
public record JobGroupView(
        Long id,
        String name,
        Long supChannelId,
        String supChannelName,
        Integer sort) {
}
