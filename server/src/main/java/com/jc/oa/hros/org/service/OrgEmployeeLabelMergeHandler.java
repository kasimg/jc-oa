package com.jc.oa.hros.org.service;

/**
 * 员工标签合并承接接口 (刀④): 组织域声明合并事实, 承接域 (审批) 实现 bean 自动登记,
 * 在组织事务内同事务直调 —— 承接方抛异常则合并整体回滚。依赖方向保持承接域→组织域。
 */
public interface OrgEmployeeLabelMergeHandler {

    /** 源标签并入目标标签: 承接方把自家载荷里对源标签 id 的引用改指目标 */
    void onEmployeeLabelMerged(OrgEmployeeLabelMergeNotifier.EmployeeLabelMerged fact);
}