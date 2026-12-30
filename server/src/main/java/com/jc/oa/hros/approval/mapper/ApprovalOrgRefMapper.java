package com.jc.oa.hros.approval.mapper;

import com.jc.oa.hros.approval.ApprovalConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 组织侧只读投影 (V145, 消费域 RefMapper 纪律): 申请人部门 / 部门负责人派生
 * (路由节点 source=dept_leader 与条件 dept_ids 的消费源)。
 */
@Mapper
public interface ApprovalOrgRefMapper {

    /** 员工部门行 (record 投影; employeeId 按员工主键, departmentId 可空) */
    record EmployeeDeptRow(long employeeId, Long departmentId) {
    }

    /** 部门行 (record 投影; leaderUserId = 负责人经员工桥翻译后的 sys_user id, 桥缺失不回行) */
    record DepartmentRow(long id, Long leaderUserId) {
    }

    /** 申请人 (sys_user id) 的员工部门 (桥接缺失/未删口径; 无行 null) */
    @Select("""
        select e.id as employeeId, e.department_id as departmentId
          from hros_employee e
         where e.deleted = false and e.sys_user_id = #{sysUserId}
         limit 1
        """)
    EmployeeDeptRow deptOfApplicant(@Param(ApprovalConstants.SYS_USER_ID) Long sysUserId);

    /** 申请账号→员工 id 投影行 (包C: 单据口径聚合按申请人账号分组后批量折员工 id; 禁写) */
    record EmployeeIdRow(long sysUserId, long employeeId) {
    }

    /**
     * 申请账号集→员工 id 批量投影 (桥接列未删行内唯一 = V108 部分唯一索引
     * uk_hros_employee_sys_user, 1:1 保分组等价; 无绑定账号不出行 = 原 inner join 桥 miss 同语义)。
     */
    @Select("""
        <script>
        select sys_user_id, id as employee_id
          from hros_employee
         where deleted = false and sys_user_id in
        <foreach collection='sysUserIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        </script>
        """)
    List<EmployeeIdRow> employeeIdsBySysUserIds(
            @Param(ApprovalConstants.SYS_USER_IDS) List<Long> sysUserIds);

    /**
     * 部门负责人 sys_user id (V163 修 id 体系串号: leader_emp_id 是 hros_employee.id,
     * 落 step.approver_user_id 前必须经员工桥翻译成 sys_user.id —— 历史实现直落员工 id,
     * 配了部门负责人的单据全员卡死)。桥缺失 = 未配置负责人口径, 调用方折跳过节点/报错。
     */
    @Select("""
        select d.id, e.sys_user_id as leaderUserId
          from hros_department d
          join hros_employee e on e.deleted = false and e.id = d.leader_emp_id
         where d.deleted = false and d.id = #{departmentId}
         limit 1
        """)
    DepartmentRow leaderOf(@Param(ApprovalConstants.DEPARTMENT_ID) Long departmentId);

    /** 部门负责人 sys_user id 批量 (条件匹配全量对账用; 桥缺失行不回; 禁写) */
    @Select("""
        select d.id, e.sys_user_id as leaderUserId
          from hros_department d
          join hros_employee e on e.deleted = false and e.id = d.leader_emp_id
         where d.deleted = false and e.sys_user_id is not null
        """)
    List<DepartmentRow> allLeaders();

    /**
     * 自申请人部门起连续 level 级的负责人 sys_user id 链 (V158 source=dept_leader_chain;
     * 递归 CTE 沿 parent_id 逐级向上, 每级取本部门负责人经员工桥翻译 —— 未配置负责人或
     * 桥缺失的层级跳过, 级数不足由调用方按 empty_node_mode 兜底)。order by lvl = 自近及远。
     */
    @Select("""
        with recursive chain as (
            select id, parent_id, leader_emp_id, 1 as lvl
              from hros_department
             where deleted = false and id = #{departmentId}
            union all
            select d.id, d.parent_id, d.leader_emp_id, c.lvl + 1
              from hros_department d
              join chain c on d.id = c.parent_id and d.deleted = false
             where c.lvl < #{levels}
        )
        select e.sys_user_id as leaderUserId
          from chain c
          join hros_employee e on e.deleted = false and e.id = c.leader_emp_id
         where c.leader_emp_id is not null and e.sys_user_id is not null
         order by lvl
        """)
    List<Long> leaderChain(@Param(ApprovalConstants.DEPARTMENT_ID) Long departmentId,
            @Param("levels") int levels);

    /** 员工侧标签绑定行 (V158 hros_emp_label_rel; tag 来源选人集投影; 禁写) */
    @Select("""
        select distinct e.sys_user_id
          from hros_emp_label_rel r
          join hros_employee e on e.deleted = false and e.id = r.employee_id
         where r.deleted = false and e.sys_user_id is not null
           and r.label_id = any(string_to_array(#{labelIdCsv}, ',')::bigint[])
        """)
    List<Long> userIdsByLabelCsv(@Param(ApprovalConstants.LABEL_ID_CSV) String labelIdCsv);

    /** 部门 × 标签交集选人集 (V163 source=dept_tag; 两 CSV 任一空集 = 自然回空; 禁写) */
    @Select("""
        select distinct e.sys_user_id
          from hros_emp_label_rel r
          join hros_employee e on e.deleted = false and e.id = r.employee_id
         where r.deleted = false and e.sys_user_id is not null
           and e.department_id = any(string_to_array(#{deptIdCsv}, ',')::bigint[])
           and r.label_id = any(string_to_array(#{labelIdCsv}, ',')::bigint[])
        """)
    List<Long> userIdsByDeptsAndTags(
            @Param(ApprovalConstants.DEPT_ID_CSV) String deptIdCsv,
            @Param(ApprovalConstants.LABEL_ID_CSV) String labelIdCsv);

    /** 申请人标签集 (刀2 empTag 条件维: 申请人员工的标签 id 投影; 无员工行/无绑定折空集; 禁写) */
    @Select("""
        select r.label_id
          from hros_emp_label_rel r
          join hros_employee e on e.deleted = false and e.id = r.employee_id
         where r.deleted = false and e.sys_user_id = #{sysUserId}
        """)
    List<Long> labelIdsOfApplicant(@Param(ApprovalConstants.SYS_USER_ID) Long sysUserId);

    /**
     * 部门子树全员选人集 (本刀 source=dept_subtree; 第 8 种来源): CSV 命中部门各自向下
     * 递归展开 (含自身), 取子树内全部在职员工的 sys_user id。与 dept_tag (交集仅直属)
     * 互补 —— 「勾整个部门」语义由此 SQL 兑现。
     */
    @Select("""
        with recursive sub as (
            select id from hros_department
             where deleted = false and id = any(string_to_array(#{deptIdCsv}, ',')::bigint[])
            union all
            select d.id
              from hros_department d
              join sub s on d.parent_id = s.id
             where d.deleted = false
        )
        select distinct e.sys_user_id
          from hros_employee e
         where e.deleted = false and e.sys_user_id is not null
           and e.department_id in (select id from sub)
        """)
    List<Long> userIdsByDeptSubtree(@Param(ApprovalConstants.DEPT_ID_CSV) String deptIdCsv);

    /**
     * 部门祖先链含自身 (本刀: 发起范围 scope_kind=2 与条件「申请部门」维的「含下级」口径):
     * 自该部门沿 parent_id 向上到根, 返回含自身的全部祖先 id —— 申请人部门只要落在
     * 勾选部门子树内, 其祖先链必与勾选集相交, 以链交集判定代替每次全子树展开 (便宜一个量级)。
     */
    @Select("""
        with recursive up as (
            select id, parent_id from hros_department
             where deleted = false and id = #{departmentId}
            union all
            select d.id, d.parent_id
              from hros_department d
              join up u on d.id = u.parent_id
             where d.deleted = false
        )
        select id from up
        """)
    List<Long> deptAncestorChain(@Param(ApprovalConstants.DEPARTMENT_ID) Long departmentId);

    /** 部门控件值闸 (控件化刀1: 绑定 hros_department 存在性; true = 存在; 禁写) */
    @Select("""
        select exists(select 1 from hros_department where deleted = false and id = #{departmentId})
        """)
    boolean deptExists(@Param(ApprovalConstants.DEPARTMENT_ID) Long departmentId);

    /** 审批人可用性行 (F 刀: available = 账号启用且桥接员工在职; displayName = 员工姓名, 无桥回落账号名) */
    record ApproverAvailabilityRow(long sysUserId, String displayName, boolean available) {
    }

    /**
     * 审批人可用性批量投影 (F 刀「审批人可用性校验」): sys_user 未删 + status=0 启用;
     * 有未删员工桥时桥接员工须在职 (ATT-1079 口径 work_status 1~3), 无桥账号 (admin/
     * 供应商门户号) 不判在职只判启用 —— 与既有链行为兼容, 不误伤非员工账号。
     * left join 挂 e.deleted = false (V108 部分唯一索引 uk_hros_employee_sys_user
     * 保未删行 1:1 不翻行); 离职/停用照样回行 (available=false) 供调用方点名。禁写。
     */
    @Select("""
        <script>
        select u.id as sys_user_id,
               coalesce(nullif(trim(e.emp_name), ''), nullif(trim(u.nickname), ''), u.username)
                   as display_name,
               (u.status = 0 and (e.id is null or e.work_status between 1 and 3)) as available
          from sys_user u
          left join hros_employee e on e.deleted = false and e.sys_user_id = u.id
         where u.deleted = false and u.id in
        <foreach collection='sysUserIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        </script>
        """)
    List<ApproverAvailabilityRow> approverAvailabilityBySysUserIds(
            @Param(ApprovalConstants.SYS_USER_IDS) List<Long> sysUserIds);

    /** 指定角色启用账号 id 集 (V327 source=role: role_key CSV 命中 sys_role → sys_user_role → 启用未删 sys_user, id 升序) */
    @Select("""
        select distinct u.id
          from sys_user u
          join sys_user_role ur on ur.user_id = u.id
          join sys_role r on r.id = ur.role_id
         where u.deleted = false and u.status = 0 and r.deleted = false
           and r.role_key = any(string_to_array(#{roleKeysCsv}, ',')::text[])
         order by u.id
        """)
    List<Long> userIdsByRoleKeysCsv(@Param(ApprovalConstants.ROLE_KEYS_CSV) String roleKeysCsv);
}
