package com.jc.oa.ar.dto;

import java.util.List;

/**
 * 批量确认收款出参 (reconcile ticket 05): 批次与核对金额 + 各应收单回读行 + 各笔回款记录。
 * 转账总额只作核对依据, 不二次计入项目/月份回款 (回款归集按 receipts 逐单行)。
 */
public record ArReceiptBatchView(String batchId, int updated, String receivedOn,
        String transferAmount, String totalAmount, List<ArReceivableView> receivables,
        List<ArReceiptView> receipts) {
}
