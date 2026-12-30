package com.jc.oa.project.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;

/**
 * POST /api/project/party-add 与 /pricing-save 请求体 (同形: id + sup + items[])。
 * sup = 供应商档案编号 (S-xxxx, 前端编号空间); items ap null = 价未定。
 */
public record ProjectPartyRequest(
        @NotBlank(message = "项目 id 为必填") String id,
        @NotBlank(message = "供应商为必填") String sup,
        @Valid List<Item> items,
        String reason) {

    /**
     * 供应商计价条目 (comboId 命中项目组合行优先; 缺省按 type|unit|stage 配对; 组内唯一 → PRJ-0005).
     * preserveRanges=true 时保留该条目既有价格区间与参考价，不因同供应商其他条目的增删改而被抹平.
     */
    public record Item(String type, String unit, String stage, Object ap, String comboId, Boolean preserveRanges) {

        public Item(String type, String unit, String stage, Object ap, String comboId) {
            this(type, unit, stage, ap, comboId, null);
        }
    }
}
