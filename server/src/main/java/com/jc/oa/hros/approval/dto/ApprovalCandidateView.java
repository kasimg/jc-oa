package com.jc.oa.hros.approval.dto;

/**
 * 审批人候选行 (GET /api/approval/candidates, V162): id + 显示名 + 启用位。
 * 登录即可读 (readRoles ["*"]) —— 替代 web/portal 借 admin 端点 /sysadmin/users 的
 * 「403 手填 id」兜底; 发起选人 / 转交 / 流程交接下拉共用。
 *
 * <p>2026-11-08 SYS_ACCOUNTS 退役刀行扩五字段 (加法不破坏既有消费): username (重名区分
 * 的 acct 语义)、role/roleName (角色代理判据, BR-SYS-8 单级并集同源解析)、type
 * (internal/supplier)、supplierId (供应商编号 S-00xx 形) —— 结算详情弹窗的审批人链与
 * 供应商确认段候选自本端点取, 账号表借道 (非 admin 403 结构性断水) 退役。</p>
 *
 * <p>刀1 选人统一行扩绑定档案三键 (均 nullable, 无档案绑定行 = null): employeeId /
 * empName / workStatus (1 试用 2 正式 3 待离职 4 已离职; 全账号视图含离职档案行,
 * 在册口径由前端派生过滤) + departmentId/departmentName (档案域消费方 —— 考勤组按部门
 * 圈选挂组吃 departmentId; 部门名 service 侧维表反查拼)。displayName = nickname
 * 空白折档案名再折用户名 (SQL 单源)。</p>
 *
 * <p>职务两键 (均 nullable, 无档案绑定或无职务 = null): jobPositionId 来源员工档案
 * job_position_id, jobPositionName 由 org 域职务字典反查拼名。</p>
 */
public record ApprovalCandidateView(long id, String username, String displayName, boolean enabled,
        String role, String roleName, String type, String supplierId,
        Long employeeId, String empName, Integer workStatus,
        Long departmentId, String departmentName,
        Long jobPositionId, String jobPositionName) {
}
