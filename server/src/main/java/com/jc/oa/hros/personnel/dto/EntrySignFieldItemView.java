package com.jc.oa.hros.personnel.dto;

/** 入职登记表单个字段项 (只读配置行, 对齐原站 field_list 的 items[] 形状)。 */
public record EntrySignFieldItemView(
        String fieldKey,
        String title,
        Integer fieldType,
        boolean required,
        boolean readonly,
        String placeholder,
        int order) {
}
