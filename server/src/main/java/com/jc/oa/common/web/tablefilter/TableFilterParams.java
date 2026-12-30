package com.jc.oa.common.web.tablefilter;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.dto.TableColumnFilterRequest;
import java.util.Map;

/**
 * 解析并校验后的表头筛选与排序参数包。
 */
public record TableFilterParams(
        Map<String, TableColumnFilterRequest> filters,
        String sortKey,
        String sortDir) {

    public static TableFilterParams empty() {
        return new TableFilterParams(Map.of(), "", "");
    }

    public boolean hasSort() {
        return OaTexts.hasText(sortKey) && OaTexts.hasText(sortDir);
    }
}
