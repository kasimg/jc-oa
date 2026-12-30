package com.jc.oa.demand.dto;

/**
 * POST /api/demand/finish 请求体: 受理人完成 (1→2, 提交验收)。
 *
 * <p>处理说明与工作量档位必填 (DEMAND-1004/1005), 状态不变由 DEMAND-1002/1010 拒。</p>
 *
 * @param id 需求 id
 * @param handleNote 处理说明 (必填 ≤1000)
 * @param workload 工作量 1 轻 / 2 中 / 3 重
 */
public record DemandFinishRequest(String id, String handleNote, Integer workload) {
}