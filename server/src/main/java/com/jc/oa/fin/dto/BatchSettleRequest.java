package com.jc.oa.fin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * POST /api/bank/batch-settle 请求体 —— 待确认批次的两个终态动作 (确认落表 / 剔除)。
 *
 * <p>V19 BR-FLOW-2「落表不可撤销」: 非待确认批次再确认一律 FIN-0004。本仓导入无行级数据
 * (见 {@link BatchAddRequest}), 故落表只翻状态 + posted_at, 不造 bank_flow 行 ——
 * 「真实导入 → 流水落库」的流水落库要靠文件解析, 属 S 线补输入后的后续单元。</p>
 *
 * @param id 批次号 (bank_pull_batch.code, 前端行 id 直接用它)
 * @param state 终态, 值域照前端两按钮 (已落表 → 1, 已剔除 → 2)
 */
public record BatchSettleRequest(
        @NotBlank(message = "缺少导入批次编号") String id,
        @NotBlank(message = "批次终态须为 已落表 / 已剔除") @Pattern(regexp = "已落表|已剔除",
                message = "批次终态须为 已落表 / 已剔除") String state) {
}
