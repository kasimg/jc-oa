package com.jc.oa.hros.org.dto;

/** 模板套用结果 (通道复用已有同名通道; createdCount = 实际新建职级数)。 */
public record JobLevelTemplateResultView(
        Long channelId,
        String channelName,
        int createdCount) {
}
