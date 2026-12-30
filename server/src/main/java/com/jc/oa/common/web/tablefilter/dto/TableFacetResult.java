package com.jc.oa.common.web.tablefilter.dto;

import java.util.List;

/**
 * 列交叉分面聚合响应载荷。
 */
public record TableFacetResult(
        List<TableFacetOptionView> items,
        int totalDistinct,
        boolean truncated) {
}
