package com.jc.oa.kbfile.mapper;

import com.jc.oa.kbfile.KbFileConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 组织树只读反查投影 (红线 19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死 deleted
 * 过滤, 禁写; 禁注入 org/datascope 域 mapper/entity)。形状照 OrgScopeRefMapper 先例。
 * 消费: 下载分配闸「会话人部门祖先链」计算 + 列表上传人当前部门装配。
 */
@Mapper
public interface KbFileOrgRefMapper {

    /** 登录人 → 员工档 (sys_user_id 桥, sys_user.dept_id 是死列不可用; 同 OrgScopeRefMapper 口径) */
    @Select("""
            select id as employeeId, department_id as departmentId from hros_employee
            where sys_user_id = #{userId} and deleted = false limit 1
            """)
    EmpDeptRef empByUser(@Param(KbFileConstants.PARAM_USER_ID) long userId);

    record EmpDeptRef(long employeeId, Long departmentId) {
    }

    /** 全量未删组织节点: 祖先链上溯与部门名装配的行源 (几百行级全量单查内存折叠) */
    @Select("""
            select id, parent_id as parentId, name from hros_department where deleted = false
            """)
    List<DeptRow> allDepartments();

    record DeptRow(long id, Long parentId, String name) {
    }

    /** 全量员工账号→部门投影 (上传人当前部门反查; 无员工档/未挂部门不返回) */
    @Select("""
            select sys_user_id as userId, department_id as departmentId from hros_employee
            where deleted = false and sys_user_id is not null and department_id is not null
            """)
    List<EmpUserDeptRow> allEmployeeDepts();

    record EmpUserDeptRow(Long userId, Long departmentId) {
    }
}