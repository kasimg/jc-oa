package com.jc.oa.hros.org.service;

/**
 * 组织事实承接接口 (2026-11-06 事件统一刀, 跨域通知统一为分发器形态):
 * 组织域只声明结构变化事实, 承接域 (人事) 实现 bean 自动登记进各事实分发器,
 * 在组织事务内被同事务直调 —— 承接方抛异常则合并/调动整体回滚。
 * 与审批回写 {@code ApprovalWritebackHandler + ApprovalWritebackNotifier} 同款形态;
 * 依赖方向保持 承接域→组织域 (实现接口), 组织域不知晓具体承接方 (员工表归人事写, 总纲 19b)。
 */
public interface OrgFactHandler {

    /** 岗位合并: 源岗位全部未删员工改挂目标岗位 (源岗位随后逻辑删, 含待入职/已离职) */
    void onJobTitleMerged(OrgPositionMergeNotifier.JobTitleMerged fact);

    /** 部门合并: 源部门在职员工 (试用/正式/待离职) 改挂目标部门 */
    void onDepartmentMerged(OrgDepartmentMergeNotifier.DepartmentMerged fact);

    /** 部门员工批量调动: 在职员工改挂目标部门 */
    void onDepartmentEmployeesMoved(OrgDepartmentEmployeeNotifier.DepartmentEmployeesMoved fact);
}
