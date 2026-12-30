package com.jc.oa.demand.dto;

/**
 * 统计分类分布行 (分类 → 本月新增单数; 按数量降序, 同数按分类名升序)。
 */
public record DemandStatsCatView(String category, long count) {
}