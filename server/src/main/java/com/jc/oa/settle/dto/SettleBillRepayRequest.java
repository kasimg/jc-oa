package com.jc.oa.settle.dto;

/** 重新发起付款 (/F78⑤, repayBill): id* note* —— 失败原因必填 (STL-0008),
 */
public record SettleBillRepayRequest(String id, String note) {
}
