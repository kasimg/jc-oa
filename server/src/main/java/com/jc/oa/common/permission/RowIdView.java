package com.jc.oa.common.permission;

/**
 * 行谓词接驳口 (FA2 面 1): bootstrap 行从 Map 切 DTO 记录直出后, 行范围谓词 (ScopeRules)
 * 对记录行不能再走键查 —— 行自报 id, 谓词按「Map 行走键读 / 记录行走本口」双轨取值。
 * 不上反射 (红线 H); bootstrap 行换记录形且行上有裁剪谓词的键, DTO 实现本口。
 */
public interface RowIdView {

    /** 行主键读值 (与 Map 行的 id 键同值同形) */
    Object rowId();
}
