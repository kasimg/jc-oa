package com.jc.oa.hros.personnel.dto;

/** 字段定义视图 (info/new 与 edit_info 共用; 自定义字段 isSystem=false)。 */
public record PersonnelFieldView(
        String fieldKey,
        String fieldName,
        int fieldGroup,
        int fieldType,
        String fieldReference,
        boolean isRequired,
        boolean isEditable,
        boolean isSystem,
        boolean isUsed,
        int maxLength,
        int fieldOrder) {
}
