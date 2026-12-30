package com.jc.oa.fin.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/bank/flow-exclude 请求体 —— 「支出解析流程」退款候选的「确认为退款并剔除」。
 *
 * <p>只认流水编号: V19 bank_flow.excluded 落 2 (退款), 一次性不可撤销 (读侧 state 出「已剔除」,
 * 退出支出统计与核销池)。剔除原因 (互转/贷款本金) 前端无入口, 恒按退款语义。</p>
 *
 * @param flowId 流水行编号 BF-015 形态
 */
public record FlowExcludeRequest(
        @NotBlank(message = "缺少流水编号") String flowId) {
}
