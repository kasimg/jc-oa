package com.jc.oa.ar.dto;

import java.util.List;

/**
 * 解除发票↔客户结算期关联请求 (ticket 07): id=发票 id, settleIds=要解除的客户结算期 id 列表,
 * reason=解除原因 (必填, 入统一业务时间线)。解除只删关联关系并触发重新核对, 不改原开票月与回款月。
 */
public record ArInvoiceUnlinkRequest(String id, List<String> settleIds, String reason) {
}
