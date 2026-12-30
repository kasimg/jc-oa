package com.jc.oa.baseoperating.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * 单基地支出列表出壳 DTO（GET /api/base-operating/expense/list），需付款审批额、累计净实付与仅备案金额严格分列。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BaseOperatingConstants.READ_KEY_EXPENSES)
public record BaseOperatingExpensesResult(
        Object rows,
        Map<String, List<String>> hiddenColumns,
        String payableTotal,
        String filingTotal,
        String netPaidTotal) {
}
