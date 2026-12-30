package com.jc.oa.ai.dto;

import com.jc.oa.ai.enums.AiMatchStatusEnum;
import java.util.List;

/**
 * 员工解析逐项视图: sourceRef 原样回传 + 匹配态/码/文案 + 候选行 (空列表 = 未找到)。
 */
public record AiEmployeeResolveItemView(String sourceRef, AiMatchStatusEnum status, String code,
        String message, List<AiEmployeeCandidateView> candidates) {
}
