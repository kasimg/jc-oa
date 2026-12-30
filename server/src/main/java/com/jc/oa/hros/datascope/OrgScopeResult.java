package com.jc.oa.hros.datascope;

import java.util.Set;

/**
 * 组织数据域可见集 (permission-governance §12.2)。
 * restricted=false = 全部 (不裁); true 时两集语义:
 *   employeeIds = 可见员工 id 集 (员工侧行判此集, null = 该域全拒);
 *   deptIds     = 可见组织节点集 (组织侧行如招聘经岗位判此集, null = 该域全拒)。
 * 白名单口径: 登录人无员工档/未挂部门 = 空集; 值不得为「行归属解析失败就放行」。
 */
public record OrgScopeResult(boolean restricted, Set<Long> deptIds, Set<Long> employeeIds) {

    public static OrgScopeResult all() {
        return new OrgScopeResult(false, null, null);
    }

    /** 组织节点集 (自动折叠集内员工; 员工侧行与组织侧行都可直接用) */
    public static OrgScopeResult ofDepts(Set<Long> deptIds, Set<Long> employeeIds) {
        return new OrgScopeResult(true, Set.copyOf(deptIds), Set.copyOf(employeeIds));
    }

    /** 仅个人: 只给员工集 (组织侧行如招聘全拒) */
    public static OrgScopeResult ofEmployees(Set<Long> employeeIds) {
        return new OrgScopeResult(true, null, Set.copyOf(employeeIds));
    }

    /** 空集: 登录人无员工档/档位值非法 (fail-closed) */
    public static OrgScopeResult none() {
        return new OrgScopeResult(true, Set.of(), Set.of());
    }
}
