package com.jc.oa.hros.attendance.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 年假方案适用范围只读反查投影 (2026-12-24; 红线 19b 跨域只读走消费域 RefMapper):
 * ① hros_department 全量未删部门 (id/parent_id) → 部门子树展开 (含下级);
 * ② sys_user_role × sys_role 启用角色持有对 → 仓库用户角色匹配 (只认 status=0 未删角色)。
 * 禁写, 只读投影; 不属于本域的写路径不碰。
 */
@Mapper
public interface AttendanceLeaveScopeRefMapper {

    /** 部门行 (id + parentId, parentId 可空 = 根) */
    record DeptRow(Long id, Long parentId) {
    }

    /** 用户直接挂载的启用角色对 */
    record UserRoleRow(Long userId, Long roleId) {
    }

    @Select("""
        select id, parent_id as parentId from hros_department where deleted = false
        """)
    List<DeptRow> allDepartments();

    @Select("""
        select ur.user_id as userId, ur.role_id as roleId
        from sys_user_role ur join sys_role r on r.id = ur.role_id
        where r.deleted = false and r.status = 0
        """)
    List<UserRoleRow> enabledUserRoles();
}