package com.jc.oa.common.web.tablefilter;

import java.util.regex.Pattern;

/**
 * 列表表头筛选、排序与分面聚合公共常量 (与前端 wire-contract 单源对齐)。
 */
public final class TableFilterConstants {

    public static final String BLANK_VALUE = "__BLANK__";
    public static final String BLANK_LABEL = "（空白）";
    public static final String SORT_ASC = "asc";
    public static final String SORT_DESC = "desc";
    public static final String SQL_ASC = "ASC";
    public static final String SQL_DESC = "DESC";
    public static final String DATE_MODE_RANGE = "range";
    public static final String DATE_MODE_MONTH = "month";
    public static final int DEFAULT_FACET_LIMIT = 200;
    public static final int MAX_FACET_LIMIT = 200;
    public static final Pattern MONTH_PATTERN = Pattern.compile("^\\d{4}-\\d{2}$");
    public static final String PARAM_PREFIX = "tf_p";
    public static final String PARAM_FACET_LIMIT = "tf_facet_limit";
    public static final String PARAM_FACET_KW = "tf_facet_kw";
    public static final String PARAM_FACET_KW_VALS = "tf_facet_kw_vals";
    public static final String COL_FACET_VAL = "facet_val";
    public static final String COL_FACET_CNT = "facet_cnt";
    public static final String COL_TOTAL_DISTINCT = "total_distinct";
    public static final String FALSE_PREDICATE = "1 = 0";

    private TableFilterConstants() {
    }
}
