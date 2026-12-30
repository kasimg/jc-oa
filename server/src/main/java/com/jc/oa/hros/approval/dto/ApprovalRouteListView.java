package com.jc.oa.hros.approval.dto;

import java.util.List;

/** 路由规则列表出参 (分页不做〔自研定案: 每型规则量级演示口径全量行〕)。 */
public record ApprovalRouteListView(List<ApprovalRouteView> rows) {
}
