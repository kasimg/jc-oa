package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotBlank;

/** 新增渠道入参 (原站弹窗: 渠道名称与类型必填, 初始状态默认停用) */
public record ChannelCreateRequest(
        @NotBlank(message = "渠道名称为必填") String name,
        @NotBlank(message = "渠道类型为必填") String type,
        String note,
        Boolean enabled) {
}
