package com.jc.oa.hros.approval.dto;

/**
 * 审批列表与交叉分面读端点共享查询参数绑定对象 (兼容既有 formType/status/kw + 新增 colFilters/sortKey/sortDir)。
 */
public record ApprovalListQueryParams(
        String formType,
        String status,
        String kw,
        String colFilters,
        String sortKey,
        String sortDir) {
}
