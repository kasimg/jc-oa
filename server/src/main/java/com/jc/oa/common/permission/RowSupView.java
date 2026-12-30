package com.jc.oa.common.permission;

/**
 * 行谓词接驳口 (FA2 面 5): settleApplies/settleBills 行从 Map 切 DTO 记录直出后, supplier self
 * 白名单行归属 (ScopeRules selfNarrowed sup 判) 对记录行不能再走键查 —— 行自报 sup, 谓词按
 * 「Map 行走 sup 键 / 记录行走本口」双轨取值 ({@link RowProjView} 同款先例, 面 1 RowIdView 同思路)。
 * 不上反射 (红线 H); self 白名单按 sup 裁行的键, 其行 DTO 实现本口。
 */
public interface RowSupView {

    /** 行 sup 读值 (与 Map 行的 sup 键同值同形) */
    Object rowSup();
}
