package com.jc.oa.settle.dto;

/** 作废结算单 (/bill-void): id* note* (意见必填)。 */
public record SettleBillVoidRequest(String id, String note) {
}
