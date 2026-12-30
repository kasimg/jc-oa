package com.jc.oa.settle.dto;

/** 标记付款结果 (/F78④, markBillFailed): id* ok* note? —— ok=true 走 mark-paid 同一套
 */
public record SettleBillMarkResultRequest(String id, Boolean ok, String note) {
}
