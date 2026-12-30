package com.jc.oa.fin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * POST /api/bank/writeoff 请求体 —— 核销确认 (前端候选行「确认核销」+ 无单据「强制表态」, V19 bank_flow_match)。
 *
 * <p>候选由前端现算 (结算链: 对方户名→供应商→待付款结算单; 报销链: 户名+金额+日期窗),
 * 服务端只认「这笔流水挂上这张单据」这个事实: 插一条 live 核销关系, 流水行的
 * state/writeOffTo/proj 由读侧现算 (契约 §1), 不新增/不改流水行本身。
 * 一笔流水最多一条 live 关系 (uk_bank_flow_match_live) → 重复核销拒 FIN-0007。</p>
 *
 * <p> 起 kind 加值域「无单据」(前端 confirmWriteOffNoDoc, 不落表态备注到展示层):
 * 该 kind 下 docId 允许为空 (doc_code 出空串 → 读侧 writeOffTo ''), 另两 kind 的 docId
 * 仍必填 (service 拦 COMMON-0001, 与 E4 抓包形状一致)。无单据核销的 alloc 金额取流水金额
 * (无单据金额可对), 不消费 amount 入参。</p>
 *
 * @param flowId 流水行编号 BF-015 形态
 * @param kind 候选类型, 值域照前端两链 + 无单据 + 费用付款 (结算付款 → 1, 报销付款/费用付款 → 2, 无单据 → 3)
 * @param docId 单据编号快照 (SB-xxx / RS-xxx / 费用单号 FY...) → doc_code; 仅「无单据」允许空
 * @param proj 单据的项目归属 code (可空挂; 反查 prj_project 得 alloc.projectId)
 * @param basis 匹配依据文案 → note (留痕, 读侧不输出; 无单据即强制表态的核销备注)
 * @param amount 候选单据金额 → alloc 行的 amount (V19 alloc 形状 [{projectId,projectName,amount}])
 */
public record WriteOffRequest(
        @NotBlank(message = "缺少流水编号") String flowId,
        @NotBlank(message = "核销类型须为 结算付款 / 报销付款 / 费用付款 / 无单据")
        @Pattern(regexp = "结算付款|报销付款|费用付款|无单据",
                message = "核销类型须为 结算付款 / 报销付款 / 费用付款 / 无单据") String kind,
        String docId,
        String proj,
        String basis,
        String amount) {
}
