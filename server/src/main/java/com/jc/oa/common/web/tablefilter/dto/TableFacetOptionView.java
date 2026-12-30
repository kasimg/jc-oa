package com.jc.oa.common.web.tablefilter.dto;

/**
 * 单个列分面候选项 (value = "__BLANK__" 时 label 固定为 "（空白）")。
 */
public record TableFacetOptionView(String value, String label, int count) {
}
