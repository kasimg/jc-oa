package com.jc.oa.common.trail.dto;

/**
 * 单个字段变更入参: field 为机器字段键 (判敏感分类), label 为展示词, before/after 为前后值快照。
 */
public record TrailFieldChangeInput(String field, String label, Object before, Object after) {

    public static TrailFieldChangeInput of(String field, String label, Object before, Object after) {
        return new TrailFieldChangeInput(field, label, before, after);
    }
}
