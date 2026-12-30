package com.jc.oa.ai.dto;

import com.jc.oa.ai.AiConstants;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * AI 项目预检/批量创建请求体: 只校验外层 items 形状; 条目级字段问题走逐项 issues 不整批拒。
 */
public record AiProjectBatchRequest(
        @NotEmpty(message = "items 不能为空")
        @Size(max = AiConstants.PROJECT_BATCH_MAX, message = "items 不能超过 500 项")
        List<AiProjectItemRequest> items) {
}
