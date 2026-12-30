package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;

/**
 * 结构化依据明细行视图 (D 刀 V234, 计划 §2.8 依据留痕的展示形式): 月度单详情展开逐行回显
 * 「这列当时怎么算的」; 字段随引擎语义可空 (kind 9 超量绩效填 overQty/price/overAmount,
 * prjFixed 带出填 fixedAmount; qty 预留通用量位)。refType=task 时 refId = 任务 id
 * (Long 经全局序列化为字符串), refName = 任务展示名, dim = 计价单位。
 */
public record PayrollMonthlyBreakdownView(
        String refType,
        Long refId,
        String refName,
        String dim,
        BigDecimal qty,
        BigDecimal price,
        BigDecimal fixedAmount,
        BigDecimal overQty,
        BigDecimal overAmount,
        BigDecimal amount) {
}
