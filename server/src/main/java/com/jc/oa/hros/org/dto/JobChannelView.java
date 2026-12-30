package com.jc.oa.hros.org.dto;

/**
 * 职级通道行视图 (行含 isGroup 分组开关 + currentLevelCount 现数,
 * 原站 channel/list 行形态 §7.5)。
 */
public record JobChannelView(
        Long id,
        String name,
        boolean isGroup,
        Integer sort,
        int currentLevelCount) {
}
