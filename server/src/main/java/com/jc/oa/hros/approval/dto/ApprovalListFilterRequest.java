package com.jc.oa.hros.approval.dto;

/**
 * 审批分页与交叉分面读服务共享筛选请求 (兼容既有 formType/status/kw + 表头筛选排序)。
 */
public record ApprovalListFilterRequest(
        Integer formType,
        Integer status,
        String kw,
        String colFilters,
        String sortKey,
        String sortDir) {
}
