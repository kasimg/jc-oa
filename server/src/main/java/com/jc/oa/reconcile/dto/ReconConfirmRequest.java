package com.jc.oa.reconcile.dto;

/**
 * 财务确认结算开票差异请求: invoiceId=销项发票 id; basisVersion=财务确认页所依据的核对依据版本
 * (过期则拦截并提示重新核对); reason=确认原因 (必填); conclusion=结论 (缺省「接受差异」)。
 */
public record ReconConfirmRequest(String invoiceId, Integer basisVersion, String reason, String conclusion) {
}
