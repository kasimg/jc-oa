package com.jc.oa.hros.recruitment.dto;

import java.math.BigDecimal;

/**
 * Offer 行视图 (全局分页 / 单候选人列表 / 详情 / 写端点回显共用)。
 * candidateName 与 positionName 由调用方批查带入 (缺失折空串, 同面试视图口径);
 * statusText 单源 RecruitmentOfferStatusEnum; salaryAmount 出 BigDecimal (全局序列化转字符串);
 * entryDate / validUntil 出 yyyy-MM-dd 词面, sentAt / createdAt 出 yyyy-MM-dd HH:mm:ss,
 * 待发态 sentAt 出空串 —— 视图列日期时刻恒 string (照 RecruitmentCandidateView 口径)。
 */
public record RecruitmentOfferView(
        Long id,
        Long candidateId,
        String candidateName,
        Long positionId,
        String positionName,
        String salaryText,
        BigDecimal salaryAmount,
        String entryDate,
        String validUntil,
        Integer status,
        String statusText,
        String sentAt,
        String opinion,
        String remark,
        String createdAt) {
}
