package com.jc.oa.ai.dto;

import java.util.List;

/**
 * 逐项问题视图: 字段 + 固定问题码 + 安全文案 + 候选列表。
 */
public record AiProjectItemIssueView(String field, String code, String message,
        List<String> candidates) {
}
