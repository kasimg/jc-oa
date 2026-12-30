package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotBlank;

/** 渠道启停入参 (抓包 channels 无 id, 以名称定位; 即时生效无二次确认) */
public record ChannelToggleRequest(
        @NotBlank(message = "渠道名称不能为空") String name) {
}
