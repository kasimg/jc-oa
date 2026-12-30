package com.jc.oa.fin.dto;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 按单核销合计出参 ({@code FinFlowMatchQuery.matchedTotalsByDoc}, 看板后台化同批 2026-11-07):
 * 键 = 核销指向的单号 (doc_code), 值 = 该单被流水核销的合计 (方向不限, 已剔除行不进)。
 * 具名 record 住 dto 包 —— service 层禁 Map 出参 (A-1), 消费域 settle 只经 {@code of(doc)}
 * 取值 (无核销 = 0), 不见裸 Map。
 */
public record FinMatchedTotalsView(Map<String, BigDecimal> byDoc) {

    /** 单号取值 (无核销 = 0) */
    public BigDecimal of(String doc) {
        return byDoc.getOrDefault(doc, BigDecimal.ZERO);
    }
}
