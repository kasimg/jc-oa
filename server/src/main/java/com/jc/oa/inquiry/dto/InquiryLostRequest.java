package com.jc.oa.inquiry.dto;

/** POST /api/inquiry/lost 请求体: 标记未成交, 原因可选. */
public record InquiryLostRequest(String id, String reason) {
}
