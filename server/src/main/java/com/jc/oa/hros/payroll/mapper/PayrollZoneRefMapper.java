package com.jc.oa.hros.payroll.mapper;

import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 薪酬区部门与基地归属只读投影 (V333/V463):
 * 1) 保密区 = 组织架构部门名 exact「镇江保密区」节点及全部下级子树;
 * 2) 基地薪酬 = base_info.operating_enabled = true 的基地绑定部门及全部下级子树;
 * 3) 纯净基地考勤组 = hros_att_group.base_id.
 * 跨域只读走消费域 RefMapper (红线 D19b, 禁写, 不改 org/personnel/base 代码)。
 */
@Mapper
public interface PayrollZoneRefMapper {

    /**
     * 保密区根部门子树 id 集 (递归 CTE, 含根节点; 部门按名精确匹配, 已删排除)。
     */
    @Select("""
        with recursive tree as (
            select id from hros_department where deleted = false and name = #{rootName}
            union all
            select d.id from hros_department d join tree t on d.parent_id = t.id
            where d.deleted = false
        )
        select id from tree
        """)
    List<Long> departmentSubtreeIds(@Param("rootName") String rootName);

    /** 全部未删部门父子投影 (Java 侧展开启用基地部门子树用) */
    record DeptNodeRow(long id, Long parentId) {
    }

    @Select("""
        select id, parent_id from hros_department
        where deleted = false
        """)
    List<DeptNodeRow> allDepartments();

    /** 已启用基地经营核算的基地及其绑定部门投影 */
    record EnabledBaseRow(long id, Long deptId) {
    }

    @Select("""
        select id, dept_id from base_info
        where deleted = false and operating_enabled = true and dept_id is not null
        """)
    List<EnabledBaseRow> enabledOperatingBases();

    /** 员工当前部门 id (未删员工; 查无/已删 = null) */
    @Select("""
        select department_id from hros_employee
        where id = #{employeeId} and deleted = false
        """)
    Long employeeDepartmentId(@Param("employeeId") long employeeId);

    /** 员工部门投影行 (批量判区) */
    record EmployeeDeptRow(long employeeId, Long departmentId) {
    }

    /** 批量员工当前部门 (未删员工; 不在结果集 = 查无/已删) */
    @Select("""
        <script>
        select id as employee_id, department_id from hros_employee
        where deleted = false and id in
        <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        </script>
        """)
    List<EmployeeDeptRow> employeeDepartments(@Param("ids") Collection<Long> ids);

    /** 考勤组成员部门投影行 (组×成员 → 员工当前部门) */
    record GroupMemberDeptRow(long groupId, long employeeId, Long departmentId) {
    }

    /** 全部未删考勤组的未删成员部门投影 (自动判区用) */
    @Select("""
        select m.group_id as group_id, m.employee_id as employee_id, e.department_id as department_id
        from hros_att_group_member m
        join hros_att_group g on g.id = m.group_id and g.deleted = false
        join hros_employee e on e.id = m.employee_id and e.deleted = false
        where m.deleted = false
        """)
    List<GroupMemberDeptRow> allGroupMemberDepts();

    /** 考勤组归属基地投影行 (hros_att_group.base_id) */
    record AttGroupBaseRow(long groupId, Long baseId) {
    }

    @Select("""
        select id as group_id, base_id from hros_att_group
        where deleted = false
        """)
    List<AttGroupBaseRow> allAttGroupBases();

    @Select("""
        select base_id from hros_att_group
        where id = #{groupId} and deleted = false
        """)
    Long attGroupBaseId(@Param("groupId") long groupId);

    /** 指定未删考勤组的未删成员部门投影 (单组自动判区用) */
    @Select("""
        select m.group_id as group_id, m.employee_id as employee_id, e.department_id as department_id
        from hros_att_group_member m
        join hros_att_group g on g.id = m.group_id and g.deleted = false
        join hros_employee e on e.id = m.employee_id and e.deleted = false
        where m.deleted = false and m.group_id = #{groupId}
        """)
    List<GroupMemberDeptRow> groupMemberDepts(@Param("groupId") long groupId);

    /** 考勤组名 (未删; 查无 = null) */
    @Select("""
        select name from hros_att_group
        where id = #{groupId} and deleted = false
        """)
    String attGroupName(@Param("groupId") long groupId);
}
