package com.jc.oa.ai.dto;

import com.jc.oa.ai.AiConstants;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/ai/v1/customers/resolve 请求体: 批量条目 1..500, name 必填 (匹配名称/简称/代号),
 * sourceRef 可选原样回传。
 */
public record AiCustomerResolveRequest(
        @NotEmpty(message = "不能为空")
        @Size(max = AiConstants.RESOLVE_BATCH_MAX, message = "不能超过 500 项")
        @Valid List<Item> items) {

    /** 单条待解析客户 */
    public record Item(
            @Size(max = AiConstants.SOURCE_REF_MAX, message = "不能超过 100 字") String sourceRef,
            @NotBlank(message = "不能为空")
            @Size(max = AiConstants.RESOLVE_NAME_MAX, message = "不能超过 200 字") String name) {
    }
}
