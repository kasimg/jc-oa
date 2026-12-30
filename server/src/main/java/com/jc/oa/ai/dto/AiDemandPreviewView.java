package com.jc.oa.ai.dto;

import java.util.List;

/**
 * AI 需求预检结果视图: 可提交性 + 归一化待提交内容 + 解析后的受理人 + 逐项问题。
 */
public record AiDemandPreviewView(boolean submittable, String title, String description,
        String category, Integer priority, String priorityText, String dueDate,
        Long handlerUserId, String handlerName, List<AiDemandIssueView> issues) {
}
