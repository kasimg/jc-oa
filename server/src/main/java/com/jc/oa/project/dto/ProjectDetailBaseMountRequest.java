package com.jc.oa.project.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;

/**
 * POST /api/project/detail-bases-save 请求体 (ticket 03):
 * 为项目内一条执行计价明细挂载/取消挂载基地并维护各基地执行参考价 (items 为空 = 全部取消挂载).
 */
public record ProjectDetailBaseMountRequest(
        @NotBlank(message = "项目 id 为必填") String id,
        @NotBlank(message = "执行计价明细 id 为必填") String detailId,
        @Valid List<BaseItem> items,
        String reason) {

    public record BaseItem(
            @NotBlank(message = "基地 id 为必填") String baseId,
            Object ap) {
    }
}
