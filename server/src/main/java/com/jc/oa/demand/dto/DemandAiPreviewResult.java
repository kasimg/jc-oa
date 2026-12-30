package com.jc.oa.demand.dto;

import java.util.List;

/**
 * AI 需求预检结果 (demand 域口径): 可提交性 + 归一化待提交内容 + 逐项问题。
 * handlerUserId 为空 = 尚未解析出有效受理人。
 */
public record DemandAiPreviewResult(boolean submittable, String title, String description,
        String category, Integer priority, String priorityText, String dueDate,
        Long handlerUserId, String handlerName, List<DemandAiIssueView> issues) {
}
