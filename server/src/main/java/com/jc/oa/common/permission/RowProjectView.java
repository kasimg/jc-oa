package com.jc.oa.common.permission;

/**
 * projects 行谓词接驳口 (FA2 面 4): 主键行从 Map 切 DTO 记录直出后, 行谓词 (projectMine 四组名
 * 裁行 / supplier self 白名单 parties 归属裁行) 对记录行不能再走键查 —— 行自报谓词取值, 谓词按
 * 「Map 行走键读 / 记录行走本口」双轨取值 ({@link RowProjView} 同款, 不上反射 红线 H)。
 * 行 id 归 {@link RowIdView}。bootstrap projects 行 DTO 实现本口。
 */
public interface RowProjectView extends RowIdView {

    /** 行上「谁算这个项目的人」四组名 (与 Map 行 pm/pms/members/assistants 键同值同形) */
    ScopeRules.People rowPeople();

    /** 行上 4 类业务关系的完整人员快照 (含 bizOwner/bizOwners, 供 ProjectTabScopeRules 同源判定) */
    default ProjectTabScopeRules.ProjectPeople rowProjectPeople() {
        return ProjectTabScopeRules.ProjectPeople.ofPeople(rowPeople());
    }

    /** 行 parties 段 (与 Map 行 parties 键同值同形; 分组元素经 {@link RowIdView} 自报 sup) */
    Object rowParties();
}
