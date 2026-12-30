package com.jc.oa.ai.dto;

import com.jc.oa.ai.enums.AiMatchStatusEnum;
import java.util.List;

/**
 * 客户解析逐项视图: sourceRef 原样回传 + 匹配态/逐项码/文案 + 候选 (按客户 id 升序)。
 */
public record AiCustomerResolveItemView(String sourceRef, AiMatchStatusEnum status, String code,
        String message, List<AiCustomerCandidateView> candidates) {
}
