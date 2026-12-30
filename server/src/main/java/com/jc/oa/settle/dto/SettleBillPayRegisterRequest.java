package com.jc.oa.settle.dto;

import java.math.BigDecimal;

/** 结算单分次付款登记 (/bill-pay-register): id* date* amount* note? ——
 *  日期 = 付款业务日 (允许补录); 金额 >0 且 ≤ 待付 (STL-0040); 待付款/支付中可登记。
 */
public record SettleBillPayRegisterRequest(String id, String date, BigDecimal amount, String note) {
}