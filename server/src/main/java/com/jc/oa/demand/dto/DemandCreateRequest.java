package com.jc.oa.demand.dto;

import java.util.List;

/**
 * POST /api/demand/create 请求体: 提交人一律会话人 (禁前端传), 受理人提交时必填指定。
 *
 * <p>分类必须命中字典 demandCat (DEMAND-1008), 受理人必须存在且启用 (DEMAND-1009);
 * 优先级缺省 = 中 (2), 期望完成日期可空, 附件 ≤5。</p>
 *
 * @param title 标题 (必填 ≤100)
 * @param description 描述 (必填 ≤2000)
 * @param category 分类 (demandCat 字典值)
 * @param priority 优先级 1 高 / 2 中 (默认) / 3 低
 * @param dueDate 期望完成日期 (yyyy-MM-dd, 可空)
 * @param handlerId 受理人 sys_user.id
 * @param attachments 附件元数据 (≤5)
 */
public record DemandCreateRequest(String title, String description, String category, Integer priority,
        String dueDate, String handlerId, List<DemandAttachRequest> attachments) {
}