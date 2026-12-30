package com.jc.oa.msg.dto;

import jakarta.validation.constraints.NotBlank;

/** 移动端推送绑定请求 (POST /api/push/bind); platform 可空。 */
public record PushBindRequest(@NotBlank String cid, String platform) {
}
