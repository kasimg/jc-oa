package com.jc.oa.ai.dto;

import com.jc.oa.ai.enums.AiProjectItemStatusEnum;
import java.util.List;

/**
 * 逐项结果视图 (预检/批量共用): 状态/码/文案/项目编号/可重试/问题列表。
 */
public record AiProjectItemView(String sourceRef, AiProjectItemStatusEnum status, String code,
        String message, String projectCode, boolean retryable,
        List<AiProjectItemIssueView> issues) {
}
