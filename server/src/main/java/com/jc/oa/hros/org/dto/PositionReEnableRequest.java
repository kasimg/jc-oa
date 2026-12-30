package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/org/position/re-enable 请求体 (原站 id + name 均必填)。
 * name 是「改名式还原」的名称闸: 须与停用前一致 (任务书口径, 与原站表单同款)。
 */
public record PositionReEnableRequest(
        @NotBlank(message = "岗位 id 为必填") String id,
        @NotBlank(message = "启用时岗位名称为必填") String name) {
}
