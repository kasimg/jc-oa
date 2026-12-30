package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 基地支出分类字典读出壳 DTO（GET /api/base-operating/expense/categories）。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_EXPENSE_CATEGORIES)
public record BaseOperatingExpenseCategoriesResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
