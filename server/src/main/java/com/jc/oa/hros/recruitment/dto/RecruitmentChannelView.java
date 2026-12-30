package com.jc.oa.hros.recruitment.dto;

/**
 * 渠道行视图 (列表/写端点回显共用)。candidateCount = 未删候选人挂档数;
 * createdAt 出 yyyy-MM-dd HH:mm:ss 词面 (视图列恒 string 口径同 AttendanceGroupView)。
 */
public record RecruitmentChannelView(
        Long id,
        String name,
        Boolean enabled,
        Integer sortOrder,
        long candidateCount,
        String createdAt) {
}
