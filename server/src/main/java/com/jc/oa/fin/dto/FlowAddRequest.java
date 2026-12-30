package com.jc.oa.fin.dto;

import java.math.BigDecimal;

/**
 * POST /api/bank/flow-add 请求体 —— /bank 页「手工录入」单笔流水 (, V19 bank_flow)。
 *
 * <p>入参形状 = 前端 {@code banks.ts manualAddFlow(ManualFlowInput)} 六键原样。落库口径:
 * direction 1 支出 2 收入, node_id/src/excluded 走列默认 (分类留空落未归类池, v14 语义),
 * batch_id 留空 = 无批次 (流水明细页「手工录入」占位列由此读侧判空)。</p>
 *
 * <p>不挂 Bean Validation (与本域其余写 DTO 同纪律): 必填/方向值域/金额>0/账户反解全在
 * {@code BankWriteService.addFlow} 拦成业务码 —— 全局校验处理器会把字段名拼进 message
 * ("summary 交易日期…"), 抢掉要回给前端的那句原话。</p>
 *
 * @param date 交易日期 YYYY-MM-DD → trade_date
 * @param dir 收入 / 支出 → direction
 * @param amount 金额 (>0)
 * @param payer 对方户名 → counterparty
 * @param account 对公账户简称 → bank_account_id 反查 (对不上 FIN-0002)
 * @param summary 摘要原文
 */
public record FlowAddRequest(
        String date,
        String dir,
        BigDecimal amount,
        String payer,
        String account,
        String summary) {
}
