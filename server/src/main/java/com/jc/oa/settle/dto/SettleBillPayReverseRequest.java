package com.jc.oa.settle.dto;

/** 红冲付款登记 (/bill-pay-reverse): id* (结算单号) paymentId* (被冲登记行) note* (原因必填)。 */
public record SettleBillPayReverseRequest(String id, String paymentId, String note) {
}
