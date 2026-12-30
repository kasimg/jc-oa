package com.jc.oa.hros.org.dto;

/**
 * 职级行视图 (GET /api/org/job-levels; 旧「序列 × 档级」字段保留兼容, 新三层字段追加在后)。
 */
public record JobLevelView(
        Long id,
        String name,
        String code,
        String series,
        String seriesName,
        Integer levelNo,
        Integer sort,
        Integer grade,
        Long channelId,
        String channelName,
        Long groupId,
        String groupName) {
}
