package com.jc.oa.hros.personnel.dto;

/**
 * 列头字段视图 (系统字段与选中列同形; 自定义字段也走本形, option 由前端补默认宽)。
 * businessType 枚举照原站: text/meta/date/avatar/name/area/textarea/label。
 */
public record PersonnelListHeaderFieldView(
        String fieldKey,
        String fieldName,
        int fieldType,
        String businessType,
        int fieldGroup,
        boolean isSystem,
        boolean isFixed,
        PersonnelHeaderOptionView option) {
}
