package com.jc.oa.common.web.tablefilter.dto;

import java.util.List;

/**
 * 单列表头筛选条件 (与前端 ColumnFilter 契约 1:1 对齐)。
 */
public record TableColumnFilterRequest(
        List<String> values,
        String contains,
        String min,
        String max,
        String dateMode,
        Boolean minExcl,
        Boolean maxExcl) {

    public TableColumnFilterRequest(List<String> values, String contains,
            String min, String max, String dateMode) {
        this(values, contains, min, max, dateMode, null, null);
    }
}
