package com.jc.oa.report.dto;

/** 汇报对象引用 (id + 显示名快照; receivers JSONB 的具名出参形状)。 */
public record ReceiverRefView(Long id, String name) {
}
