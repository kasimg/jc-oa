package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;

/**
 * 计薪单行级编辑留痕行 (C-2 贴片刀 V240; 格级 ▲ 历史浮层消费, 最新在前由查询保证)。
 * oldAmount→newAmount = 变更轨迹 (值变即落痕不抵消); sourceText 词面单源
 * PayrollMonthlyEditSourceEnum; reason = 冲销/恢复原因 (revert 行); operatorName = 操作人快照。
 */
public record PayrollMonthlyEditLogRowView(
        String time,
        BigDecimal oldAmount,
        BigDecimal newAmount,
        Integer source,
        String sourceText,
        String reason,
        String operatorName) {
}
