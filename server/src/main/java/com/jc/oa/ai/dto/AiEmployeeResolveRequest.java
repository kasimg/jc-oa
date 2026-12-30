package com.jc.oa.ai.dto;

import com.jc.oa.ai.AiConstants;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/ai/v1/employees/resolve 请求体: 批量条目 1..500, name 必填 (匹配显示名),
 * username 可选消歧; sourceRef 可选原样回传。
 */
public record AiEmployeeResolveRequest(
        @NotEmpty(message = "不能为空")
        @Size(max = AiConstants.RESOLVE_BATCH_MAX, message = "不能超过 500 项")
        @Valid List<Item> items) {

    /** 单条待解析员工 */
    public record Item(
            @Size(max = AiConstants.SOURCE_REF_MAX, message = "不能超过 100 字") String sourceRef,
            @NotBlank(message = "不能为空")
            @Size(max = AiConstants.RESOLVE_NAME_MAX, message = "不能超过 200 字") String name,
            @Size(max = AiConstants.RESOLVE_USERNAME_MAX, message = "不能超过 64 字") String username) {
    }
}
