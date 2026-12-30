package com.jc.oa.hros.datascope;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 组织数据域只读反查 (跨表消费走本域 *RefMapper, 禁碰 org/system 域 Mapper——总纲 19b):
 * sys_user.data_scope 档位、sys_user_scope_node 手动清单、hros_employee/hros_department
 * 两张树的行集 (可见集计算全内存折叠, 同 PayrollReportReadService.deptCost 手法)。
 */
@Mapper
public interface OrgScopeRefMapper {

    /** 账号档位 (未删行; 查无 = 无效账号 → 空集 fail-closed) */
    @Select("select data_scope from sys_user where id = #{userId} and deleted = false")
    Integer dataScopeOfUser(@Param(OrgScopeConstants.PARAM_USER_ID) long userId);

    /** 手动清单勾选节点 (data_scope=2 时生效) */
    @Select("select dept_id from sys_user_scope_node where user_id = #{userId}")
    List<Long> scopeNodes(@Param(OrgScopeConstants.PARAM_USER_ID) long userId);

    /** 登录人 → 员工档 (sys_user_id 桥, sys_user.dept_id 是死列不可用) */
    @Select("select id as employeeId, department_id as departmentId from hros_employee "
            + "where sys_user_id = #{userId} and deleted = false limit 1")
    EmpDeptRef empByUser(@Param(OrgScopeConstants.PARAM_USER_ID) long userId);

    record EmpDeptRef(long employeeId, Long departmentId) {
    }

    /** 全量未删员工 (id + 部门): 可见员工集折叠源 (几百行级, 同薪酬报表先例) */
    @Select("select id as employeeId, department_id as departmentId from hros_employee "
            + "where deleted = false")
    List<EmpDeptRef> allEmployees();

    /** 全量未删组织节点: 子树 BFS / 边界上溯的行源 */
    @Select("select id, parent_id as parentId, category from hros_department where deleted = false")
    List<DeptRow> allDepartments();

    record DeptRow(long id, Long parentId, Integer category) {
    }
}
