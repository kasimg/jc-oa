package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 更新自定义字段请求 (按 field_key 定位, 非主键 id)。 */
public record PersonnelCustomFieldUpdateRequest(
        @NotBlank(message = "字段键不能为空") String fieldKey,
        @NotBlank(message = "字段名称不能为空") @Size(max = 100, message = "字段名称过长") String fieldName,
        @NotNull(message = "字段分组不能为空") Integer fieldGroup,
        @NotNull(message = "字段类型不能为空") Integer fieldType,
        @Size(max = 1000, message = "选项串过长") String fieldReference,
        Boolean isRequired,
        Integer maxLength) {
}
