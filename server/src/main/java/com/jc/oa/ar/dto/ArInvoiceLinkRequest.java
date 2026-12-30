package com.jc.oa.ar.dto;

import java.util.List;

/**
 * 发票关联客户结算期请求 (先开票后补关联): id=发票 id, settleIds=本项目客户结算期 id 列表。
 */
public record ArInvoiceLinkRequest(String id, List<String> settleIds) {
}
