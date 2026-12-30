package com.jc.oa.demand.dto;

/**
 * 「单 id + 理由」请求体: 驳回 0→4 / 撤回 0→5 / 退回 2→1 / 强制完成 2→3。
 *
 * <p>四动作理由均必填 (DEMAND-1007); 受理 (0→1) 复用本形, reason 忽略。</p>
 *
 * @param id 需求 id
 * @param reason 理由 (必填 ≤1000)
 */
public record DemandReasonRequest(String id, String reason) {
}