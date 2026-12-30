package com.jc.oa.reconcile.dto;

/** 重新核对请求: invoiceId=销项发票 id (按当前单据/关联/金额重算并更新核对状态)。 */
public record ReconRecheckRequest(String invoiceId) {
}
