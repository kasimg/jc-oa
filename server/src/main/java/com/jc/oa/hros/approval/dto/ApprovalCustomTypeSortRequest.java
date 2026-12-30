package com.jc.oa.hros.approval.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * POST /api/approval/customtype/sort 请求体 (刀3 模板列表行拖拽): {formType, sort} 数组
 * 一次性全量重排 (前端拖拽后按新序 1..n 全表落库, 同事务)。写点 approval.flowdef.edit
 * (与模板其余写口同点)。form_type 无未删行拒 APR-1133。
 */
public record ApprovalCustomTypeSortRequest(
        @NotEmpty(message = "排序列表为必填") @Valid List<Item> items) {

    /** 重排明细行: 模板类型码 + 新排序值 */
    public record Item(
            @NotNull(message = "模板类型码为必填") Integer formType,
            @NotNull(message = "排序值为必填") Integer sort) {
    }
}
