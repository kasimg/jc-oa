package com.jc.oa.ai.dto;

/**
 * AI 敏感金额确认尝试请求 (客户结算入账/费用确认/付款确认等): 一律拒绝, 须有权人员在 OA 正式确认。
 */
public record AiOperatingConfirmRequest(String action, String project, String month, String amount,
        String remark) {
}
