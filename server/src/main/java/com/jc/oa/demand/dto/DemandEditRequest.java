package com.jc.oa.demand.dto;

import java.util.List;

/**
 * POST /api/demand/edit 请求体: 只有提交人且只有「待受理」可改内容。
 *
 * <p>可改 标题/描述/分类/优先级/期望日期/附件; 受理人与提交人不可改 (受理后编辑 = DEMAND-1003,
 * 发错人由 admin 驳回或改派)。每次成功编辑写一行 edit 流水。</p>
 */
public record DemandEditRequest(String id, String title, String description, String category,
        Integer priority, String dueDate, List<DemandAttachRequest> attachments) {
}