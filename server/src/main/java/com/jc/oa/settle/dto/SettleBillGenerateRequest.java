package com.jc.oa.settle.dto;

/** 结算单生成 (/F78①, generateBillsFor): sup acct* —— 收款账户发起时必选 (本供应商账号字面,
 *  含备用账户), 随成单绑死; 协议号/签署日期一律读供应商档案当前值。 */
public record SettleBillGenerateRequest(String sup, String acct) {
}