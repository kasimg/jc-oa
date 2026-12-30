package com.jc.oa.hros.recruitment.dto;

import java.util.List;

/**
 * 人才库行视图 (分页 / 详情 / 写端点回显共用)。
 * candidateName/mobile/statusText 由调用方批查本域候选人带入 (候选人已删折空串, 同面试视图口径);
 * tags 为 JSONB 数组快照 (脏行折跳过, 展示位不炸列表, 同渠道快照口径);
 * joinedAt = created_at 词面 (入池时间单源〔自研定案〕, 不另建列)。
 */
public record RecruitmentTalentpoolView(
        Long id,
        Long candidateId,
        String candidateName,
        String mobile,
        Integer status,
        String statusText,
        List<String> tags,
        String remark,
        String joinedAt) {
}
