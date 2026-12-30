package com.jc.oa.settle.dto;

/** 结算单财务审批 (/F78②, approveBill): id* pass* note? —— 收款账户发起时已绑,
 *  审批只读不改绑 (旧客户端多传的 bank/acct 由 Jackson 忽略)。
 */
public record SettleBillApproveRequest(String id, Boolean pass, String note) {
}
