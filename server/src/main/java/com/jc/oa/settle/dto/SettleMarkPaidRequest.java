package com.jc.oa.settle.dto;

import java.util.List;

/** 标记支付成功 (契约 §2 /mark-paid, markPaid 结算单部分): ids[]* note? —— 批量,
 */
public record SettleMarkPaidRequest(List<String> ids, String note) {
}
