package com.jc.oa.demand.dto;

/**
 * POST /api/demand/reassign 请求体: admin 在待受理期改派受理人 (受理后锁定)。
 *
 * <p>新受理人必须存在且启用 (DEMAND-1009); 流水 admin_override=true, 新受理人收「已改派」通知。</p>
 */
public record DemandReassignRequest(String id, String handlerId) {
}