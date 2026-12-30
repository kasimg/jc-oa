package com.jc.oa.hros.approval.mapper;

import com.jc.oa.hros.approval.ApprovalConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * sys_user 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死 deleted
 * 过滤, 禁写)。审批域消费场景两个: ① 单据/链上人名展示 (申请人/审批人 nickname 拼列);
 * ② 发起时审批人存在性校验 (id 必须在未删且启用行集内 —— 停用号不能登录, 入链即死档)。
 * 禁注入 system 域 mapper/entity —— 照 PrjPersonnelRefMapper 只读先例。
 */
@Mapper
public interface ApprovalUserRefMapper {

    /** 用户投影行 (id + 显示名 + 启用位; nickname 空折用户名, 展示名不为空串) */
    record UserRow(long userId, String nickname, boolean enabled) {
    }

    /**
     * 全部未删账号 (沙箱账号量级 = 演示十数位, 全量单查一次拼 Map,
     * 同 personnel 域维表「单表投影 + Java 拼」口径; 禁写, 只读)。
     * 拼名场景用全量行 (停用人已入链仍要能显示名), 选人闸场景按 enabled 过滤。
     * 刀4: displayName 三级兜底口径与 {@link #candidates} 对齐 (nickname 空白折档案名
     * 再折用户名, SQL 单源 —— 刀1 漏网面, 各列表行显示名从用户名修正为档案名)。
     */
    @Select("""
        select u.id as user_id,
               coalesce(nullif(trim(u.nickname), ''), e.emp_name, u.username) as nickname,
               u.status = 0 as enabled
        from sys_user u
        left join hros_employee e on e.sys_user_id = u.id and e.deleted = false
        where u.deleted = false
        """)
    List<UserRow> activeUsers();

    /** 候选投影行 (V162: id + 显示名 + 启用位; 2026-11-08 SYS_ACCOUNTS 退役刀行扩 username/userType
     *  供角色代理与供应商归属判据 —— 供应商归属/角色解析不在单表, 由 ApprovalQueryService 组装;
     *  刀1 选人统一: 行扩绑定档案三列 employeeId/empName/workStatus + departmentId
     *  (部门名 service 侧维表反查拼, 照旧 person/candidates 口径), 无档案绑定 = null;
     *  职务两键刀: 行尾加 jobPositionId (档案列直取, 职务名 service 侧字典反查拼)) */
    record CandidateRow(long userId, String username, String displayName, boolean enabled, Integer userType,
            Long employeeId, String empName, Integer workStatus, Long departmentId, Long jobPositionId) {
    }

    /**
     * 审批人候选 (V162 登录即可读面, status=0 为启用): 未删账号全量单查, 唯演示种子账号
     * (remark「演示: 」前缀, 2026-11-13 生产修复) 例外 —— 候选是选人下拉, 演示行不该被真人选中;
     * 拼名/选人闸仍走 {@link #activeUsers()} (已入链的演示行要能显示名与过校验)。
     * 量级口径同 activeUsers; 替代 web/portal 借 /sysadmin/users 的 403 手填兜底;
     * 2026-11-08 行扩后兼作 biz 选人候选单源, SYS_ACCOUNTS 借道退役。
     * 刀1 选人统一: sys_user 主表 left join hros_employee (绑定链 e.sys_user_id = u.id,
     * 软删档案不 join) 出档案三列 + 部门 id (考勤组按部门圈选挂组等档案域消费方吃;
     * 部门名维表反查 Java 拼); displayName 三级兜底 nickname 空白折档案名再折用户名
     * (SQL 单源) —— 停用行照出 enabled=false 由前端滤。
     * 职务两键刀: select 列表加档案 job_position_id (职务名 org 域字典反查 Java 拼, 无新增 join)。
     */
    @Select("""
        select u.id as user_id, u.username,
               coalesce(nullif(trim(u.nickname), ''), e.emp_name, u.username) as display_name,
               u.status = 0 as enabled, u.user_type,
               e.id as employee_id, e.emp_name, e.work_status, e.department_id,
               e.job_position_id
        from sys_user u
        left join hros_employee e on e.sys_user_id = u.id and e.deleted = false
        where u.deleted = false
          and (u.remark is null or u.remark not like #{demoPrefix} || '%')
        order by u.id
        """)
    List<CandidateRow> candidates(String demoPrefix);

    /** 成员控件值闸 (控件化刀1: 绑定 sys_user 存在性; 未删口径同上, true = 存在) */
    @Select("""
        select exists(select 1 from sys_user where deleted = false and id = #{sysUserId})
        """)
    boolean userExists(@Param(ApprovalConstants.SYS_USER_ID) Long sysUserId);

    /**
     * 发起人显示名 LIKE 命中的账号 id 集 (刀4 /todo kw 筛): displayName 三级兜底口径
     * 同 {@link #candidates} (nickname 空白折档案名再折用户名, SQL 单源); 名字反查
     * 钦定 RefMapper 投影形态 (红线 19b), 消费方按 id 集 IN 回单据查询, 禁写。
     */
    @Select("""
        select u.id
        from sys_user u
        left join hros_employee e on e.sys_user_id = u.id and e.deleted = false
        where u.deleted = false
          and coalesce(nullif(trim(u.nickname), ''), e.emp_name, u.username)
              ilike '%' || #{kw} || '%'
        """)
    List<Long> userIdsNameLike(@Param(ApprovalConstants.KW) String kw);
}
