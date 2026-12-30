package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;

/** 通用 id 请求体 —— 删除/确认离职等单 id 端点共用 (id 非数字与查无同折 *_NOT_FOUND)。 */
public record PersonnelIdRequest(
        @NotBlank(message = "id 为必填") String id) {
}
