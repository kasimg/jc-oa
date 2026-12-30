package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/personnel/transfer/cancel 请求体 (撤销待生效异动单; 原因空 = 默认「撤销异动」)。 */
public record TransferCancelRequest(
        @NotBlank(message = "id 为必填") String id,
        @Size(max = 200, message = "撤销原因过长") String reason) {
}
