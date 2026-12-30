package com.jc.oa.report.dto;

import java.util.List;

/**
 * GET /api/work-report 随行下发的能力旗标 (服务端单源, 前端据此显隐全员/部门签与管理按钮):
 * 业务代码只判点/读角色部门范围, 角色名不在此出现。
 */
public record WorkReportAccessView(
        /** 可查看全员汇报 (act:report.viewAll, admin 恒通) */
        boolean canViewAll,
        /** 可查看部门汇报 (act:report.dept, admin 恒通) */
        boolean canViewDept,
        /** 可管理工作汇报白名单 (act:report.whitelist) */
        boolean canManageWhitelist,
        /** admin 部门汇报视为全部部门 (其余角色按 deptIds 子树并集) */
        boolean deptAll,
        /** 当前角色有效部门范围根节点 id (父继承 ∪ 自选; admin 或未持点时为空) */
        List<String> deptIds) {
}