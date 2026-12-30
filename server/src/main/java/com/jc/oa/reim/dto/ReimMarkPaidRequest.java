package com.jc.oa.reim.dto;

import java.util.List;

/**
 * 批量标记支付请求 (契约 §2 /mark-paid): ids[]* note?。
 * note 供 AP 页接线透传留痕扩展 (结算单侧), 本域 log 文案固定; 非待付款静默跳过。
 */
public record ReimMarkPaidRequest(List<String> ids, String note) {
}
