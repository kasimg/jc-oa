package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;

/** 通用删除请求体 —— 各实体 delete 端点共用 (id 非数字与查无同折各域 *_NOT_FOUND)。 */
public record OrgIdRequest(
        @NotBlank(message = "id 为必填") String id) {
}
