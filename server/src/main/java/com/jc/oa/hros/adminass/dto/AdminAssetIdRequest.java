package com.jc.oa.hros.adminass.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 通用单 id 请求体 (报废/归还用; id 字符串全局口径, 非数字折「查无」ADM-1001)。 */
public record AdminAssetIdRequest(
        @NotBlank(message = "id 为必填") @Size(max = 20, message = "id 过长") String id) {
}
