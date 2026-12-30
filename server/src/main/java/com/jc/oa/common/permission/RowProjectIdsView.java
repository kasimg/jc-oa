package com.jc.oa.common.permission;

import java.util.List;

/**
 * 行谓词接驳口 (T-304): projectScopeKeys 连带行裁对「projectIds 数组形」行的接驳 ——
 * contracts↔projects 多对多 (V31), 行上无单值 proj 可报, 报 projectIds 全集,
 * {@link ScopeRules#deriveInScopeAny} 数组分支任一命中即在范围。单值行仍走
 * {@link RowProjView} 先例双轨, Map 行不受影响。
 */
public interface RowProjectIdsView {

    /** 行 projectIds 全集 (与 Map 形行的 proj 键同 id 域; null/空 = 不命中) */
    List<String> rowProjectIds();
}
