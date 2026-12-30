package com.jc.oa.ar.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 批量确认收款请求 (reconcile ticket 05): 同一客户跨项目选择多张待收应收单,
 * receivedOn=一次登记的实际到账日, transferAmount=本笔转账金额 (须等于选中各单合计)。
 */
public record ArConfirmPayBatchRequest(List<String> ids, String receivedOn, BigDecimal transferAmount) {
}
