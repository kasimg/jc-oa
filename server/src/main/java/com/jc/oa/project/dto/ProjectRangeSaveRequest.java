package com.jc.oa.project.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * POST /api/project/range-save 请求体: combo 定位条目, range 为区间内容;
 * idx 空 = 新增区间, 有值 = 编辑第 idx 条 (0 起)。
 */
public record ProjectRangeSaveRequest(
        @NotBlank(message = "项目 id 为必填") String id,
        @NotBlank(message = "供应商为必填") String sup,
        @NotNull(message = "计价条目组合为必填") Combo combo,
        @NotNull(message = "区间内容为必填") @Valid Range range,
        Integer idx,
        String reason) {

    /** 计价条目组合 (type|unit|stage) */
    public record Combo(String type, String unit, String stage, String comboId) {
    }

    /** 区间行: 闭区间日粒度, from / to 必填; note 留痕文案 */
    public record Range(Object ap, Object ar,
            @NotBlank(message = "区间开始日期为必填") String from,
            @NotBlank(message = "区间结束日期为必填") String to,
            String note) {
    }
}
