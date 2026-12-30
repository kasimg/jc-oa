package com.jc.oa.project.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * POST /api/project/range-del 请求体: combo + idx 定位要删的区间;
 * 删空后条目 ap 置 null (价未定, 契约 §2)。
 */
public record ProjectRangeDelRequest(
        @NotBlank(message = "项目 id 为必填") String id,
        @NotBlank(message = "供应商为必填") String sup,
        @NotNull(message = "计价条目组合为必填") Combo combo,
        @NotNull(message = "区间序号为必填") Integer idx,
        String reason) {

    /** 计价条目组合 (type|unit|stage) */
    public record Combo(String type, String unit, String stage, String comboId) {
    }
}
