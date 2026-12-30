package com.jc.oa.hros.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/recruitment/offer/accept 与 /offer/decline 共用请求体 (候选人回执登记)。
 * opinion = 候选人回复意见 (可空, 落 offer.opinion 留痕位, 同面试 finish opinion 口径);
 * send/withdraw 只带 id, 复用通用 RecruitmentIdRequest。
 */
public record RecruitmentOfferReplyRequest(
        @NotBlank(message = "id 为必填") @Size(max = 20, message = "id 过长") String id,
        @Size(max = 500, message = "回复意见过长") String opinion) {
}
