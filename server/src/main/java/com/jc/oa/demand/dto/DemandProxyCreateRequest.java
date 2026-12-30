package com.jc.oa.demand.dto;

import java.util.List;

/**
 * POST /api/demand/proxy-create 请求体: admin 代录 (指定提交人与受理人)。
 *
 * <p>走同一状态机 (仍为待受理, 受理后受理); 提交人必须是存在且启用的 OA 账号, 代录行 proxy=true,
 * 流水 proxy_create 且 admin_override=true。</p>
 */
public record DemandProxyCreateRequest(String submitterId, String handlerId, String title,
        String description, String category, Integer priority, String dueDate,
        List<DemandAttachRequest> attachments) {
}