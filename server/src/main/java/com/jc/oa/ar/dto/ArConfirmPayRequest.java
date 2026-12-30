package com.jc.oa.ar.dto;

/**
 * 确认收款请求 (契约 §2 /confirm-pay): id*, receivedOn* 实际到账日 (yyyy-MM-dd)。
 * 本期一次确认整张应收单全额到账; 不再默认操作当天; 已回款再点 → AR-0002 (不可撤回)。
 */
public record ArConfirmPayRequest(String id, String receivedOn) {
}
