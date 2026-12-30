package com.jc.oa.hros.recruitment.dto;

/**
 * 候选人行视图 (分页/详情/写端点回显共用)。
 * channelName 由调用方从本域渠道批查带入 (缺失折空串, 同考勤组名口径);
 * positionId 可空 = 未挂职位 (V114 起可空增量), positionName 走 org 岗位只读反查批查带入;
 * statusText 单源 RecruitmentStageEnum (档位文案禁散写)。
 */
public record RecruitmentCandidateView(
        Long id,
        String name,
        String mobile,
        String intentPosition,
        Long positionId,
        String positionName,
        Long channelId,
        String channelName,
        Integer status,
        String statusText,
        String remark,
        String applyDate,
        String createdAt) {
}
