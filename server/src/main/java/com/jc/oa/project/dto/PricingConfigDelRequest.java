package com.jc.oa.project.dto;

import jakarta.validation.constraints.NotBlank;

/** 配置面删除请求体 (客户环节 / 因子 / 组合模板共用: id = 行 id)。 */

public record PricingConfigDelRequest(
        @NotBlank(message = "id 为必填") String id) {
}
