package com.jc.oa.ai.dto;

import com.jc.oa.demand.dto.DemandAttachRequest;
import java.util.List;

/**
 * AI 需求预检/提交请求体: 与 OA 需求表单同形 (提交人恒取密钥实际员工; handlerId 缺省走默认受理人)。
 */
public record AiDemandRequest(String title, String description, String category, Integer priority,
        String dueDate, String handlerId, List<DemandAttachRequest> attachments) {
}
