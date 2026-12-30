package com.jc.oa.common.web.tablefilter;

import com.jc.oa.common.web.ErrorCode;

/**
 * 列表表头筛选、排序与分面公共错误码 (TF-1xxx)。
 */
public enum TableFilterErrorCode implements ErrorCode {

    TABLE_FILTER_JSON_INVALID("TF-1001", "列筛选条件 JSON 格式不合法"),
    TABLE_FILTER_COL_INVALID("TF-1002", "不支持的筛选、排序或分面列: {}"),
    TABLE_FILTER_COL_FORBIDDEN("TF-1003", "无权访问列: {}"),
    TABLE_FILTER_SORT_INVALID("TF-1004", "不支持的排序参数: {}"),
    TABLE_FILTER_VALUE_INVALID("TF-1005", "列「{}」筛选值格式不合法: {}"),
    TABLE_FILTER_FACET_COL_REQUIRED("TF-1006", "分面列参数 facetCol 不能为空");

    private final String code;
    private final String message;

    TableFilterErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
