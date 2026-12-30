package com.jc.oa.inquiry.dto;

/** POST /api/inquiry/link 请求体: 成交立项后按项目编号关联目标项目. */
public record InquiryLinkRequest(String id, String projectCode) {
}
