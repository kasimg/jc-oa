package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/org/position/valid-exist-name 请求体 (原站 POST {name}, 编辑态可带 id 排除自身)。
 * id 可空: 新增查重不传; 编辑查重传当前行, 避免把自己判成重名。
 */
public record PositionValidNameRequest(
        @NotBlank(message = "岗位名称为必填") @Size(max = 100, message = "岗位名称过长") String name,
        String id) {
}
