package com.jc.oa.fin.dto;

/** bankRules 行出参 (前端 ParseRule 六键, 原站同为账户级一行; skip_rows 空归 0)。 */
public record FinRuleRowView(String id, String name, String format, String account,
        Integer headerRows, boolean enabled) {
}
