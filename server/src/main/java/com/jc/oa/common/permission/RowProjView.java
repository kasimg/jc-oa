package com.jc.oa.common.permission;

/**
 * 行谓词接驳口 (FA2 面 2): projectScopeKeys 连带行裁 (③④ deriveInScope) 的行从 Map 切 DTO
 * 记录直出后, 谓词对记录行不能再走键查 —— 行自报 proj, 谓词按「Map 行走 proj 键 /
 * 记录行走本口」双轨取值 ({@link RowIdView} 同款先例, 面 1 供 self 白名单 id 用)。
 * 不上反射 (红线 H); bootstrap 行换记录形且键在 projectScopeKeys 的 DTO 实现本口。
 */
public interface RowProjView {

    /** 行 proj 读值 (与 Map 行的 proj 键同值同形) */
    Object rowProj();
}
