package com.jc.oa.hros.recruitment.dto;

/**
 * 面试安排行视图 (按候选人列表 / 全局视角分页 / 写端点回显共用)。
 * candidateName 与 positionName 由调用方批查带入 (缺失折空串, 同渠道名口径);
 * wayText / statusText 单源 RecruitmentInterviewWayEnum 与 RecruitmentInterviewStatusEnum;
 * interviewAt 出 yyyy-MM-dd HH:mm:ss 词面, 视图列恒 string (照 RecruitmentCandidateView 口径)。
 */
public record RecruitmentInterviewView(
        Long id,
        Long candidateId,
        String candidateName,
        Long positionId,
        String positionName,
        String interviewAt,
        Integer way,
        String wayText,
        String place,
        Integer status,
        String statusText,
        String opinion,
        String remark,
        String createdAt) {
}
