package com.jc.oa.reconcile.dto;

/** 填写差异说明请求: invoiceId=销项发票 id; note=差异说明 (商务或财务填写后转处理中)。 */
public record ReconExplainRequest(String invoiceId, String note) {
}
