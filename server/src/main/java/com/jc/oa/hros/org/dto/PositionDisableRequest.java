package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/org/position/disable 请求体 (原站 body 仅 id 必填)。
 * closeDate/closeReason 都非必填 (§7.3 seq=144~150 实测): 传了落库, 不传留空。
 */
public record PositionDisableRequest(
        @NotBlank(message = "岗位 id 为必填") String id,
        String closeDate,
        @Size(max = 200, message = "停用原因过长") String closeReason) {
}
