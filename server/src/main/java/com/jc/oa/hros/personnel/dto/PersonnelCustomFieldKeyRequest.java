package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;

/** 按 field_key 操作自定义字段的请求 (更新/删除共用)。 */
public record PersonnelCustomFieldKeyRequest(
        @NotBlank(message = "字段键不能为空") String fieldKey) {
}
