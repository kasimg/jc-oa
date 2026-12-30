package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 新建自定义字段请求 (field_key 由服务端生成 field_ + 6 位数字, 客户端不可指定)。 */
public record PersonnelCustomFieldSaveRequest(
        @NotBlank(message = "字段名称不能为空") @Size(max = 100, message = "字段名称过长") String fieldName,
        @NotNull(message = "字段分组不能为空") Integer fieldGroup,
        @NotNull(message = "字段类型不能为空") Integer fieldType,
        @Size(max = 1000, message = "选项串过长") String fieldReference,
        Boolean isRequired,
        Integer maxLength) {
}
