package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 单基地支出详情出壳 DTO（GET /api/base-operating/expense/detail）。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_EXPENSE_DETAIL)
public record BaseOperatingExpenseDetailResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
