package com.jc.oa.ai.dto;

import com.jc.oa.project.dto.ProjectSaveRequest;
import java.util.List;

/**
 * AI 项目条目输入 (字段与网页 create 同形; pricingRows 复用平铺行形状)。
 */
public record AiProjectItemRequest(
        String sourceRef,
        String name,
        String customerId,
        List<String> pms,
        List<String> bizOwners,
        List<String> assistants,
        String started,
        String deadline,
        Object accuracy,
        Integer insiders,
        List<String> members,
        List<String> tags,
        List<String> customerContacts,
        List<String> customerStageIds,
        List<ProjectSaveRequest.PricingRow> pricingRows) {
}
