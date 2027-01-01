package com.jc.oa.baseoperating.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 基地门户批量领取任务请求（服务端幂等去重 + 拦截暂停/已结束项目）。
 */
public record BasePortalTaskBatchClaimRequest(
        @NotNull(message = "请选择所属基地") Long baseId,
        @NotEmpty(message = "请至少选择一条任务") List<Long> taskIds) {
}
