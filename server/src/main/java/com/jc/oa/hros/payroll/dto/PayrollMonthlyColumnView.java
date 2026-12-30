package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 计薪单列值明细视图 (单人详情逐项目金额, 决策基线4 详情读面)。
 * 逐列取自 monthly.item_values 快照 (列名/取值方式都是生成时点快照, 不受后续改名影响);
 * valueKindText 出计算类型词面 (能力表 PayrollItemValueKindEnum); 应发/实发/计税聚合布尔不进本视图
 * (详情只看金额, 聚合口径在计算服务单源, 回显不重复携带)。
 * 2026-11-09 组件化刀: editable = 月度单可改 (固定值改金额 / 有手填部分的类型改手填, 同写侧闸口径);
 * manual = 手填部分 (D6 日报扣款); basis = 计算依据; warning = 缺数据未计原因 (刀 B 依据抽屉消费);
 * D 刀 V234: breakdown = 结构化依据明细 (§2.8, kind 9 超量绩效 / prjFixed 带出必填, 其余列恒 null);
 * C-2 贴片刀 V240: overridden = 引擎列覆盖贴片在位 (网格贴片格徽标); origAmount = 原计算值留档
 * (悬停对照 / 恢复依据; 无贴片恒 null)。
 */
public record PayrollMonthlyColumnView(
        Long itemId,
        String itemName,
        Integer valueKind,
        String valueKindText,
        BigDecimal amount,
        boolean editable,
        BigDecimal manual,
        String basis,
        String warning,
        List<PayrollMonthlyBreakdownView> breakdown,
        Boolean overridden,
        BigDecimal origAmount) {
}
