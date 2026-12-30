package com.jc.oa.hros.approval.mapper;

import com.jc.oa.hros.approval.ApprovalAttendanceRuleTexts;
import com.jc.oa.hros.approval.ApprovalConstants;
import java.math.BigDecimal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.time.LocalDate;

/**
 * 考勤侧只读投影 (V145, 消费域 RefMapper 纪律 红线 D19b: 单表/关系投影 + 写死 deleted
 * 过滤 + 禁写) —— 时长折算需申请人班次工时口径: sys_user → employee(桥接) → 组成员 → 组 → 班次。
 * 关系查询用例 (19b: 一条 SQL 放消费域 mapper), 与 attendance 域 AttendanceApprovalRefMapper
 * 反向同构 (那边 approval 表投影, 这边 attendance 表投影)。
 * 工资考勤全链刀② 扩假种规则行投影 (发起口规则预检 ApprovalAttendanceRuleValidator 消费:
 * unit/has_balance/min_minutes); 调休余额分钟/天制额度余额是考勤域口径, 期②已搬归属域
 * (端口 {@code ApprovalLeaveBalanceQuery}, attendance 域实现)。
 */
@Mapper
public interface ApprovalAttendanceRefMapper {

    /** 员工班次工时行 (record 投影; work_hours 班次工时, 桥接/挂组/班次任一缺失 = null) */
    record ShiftHoursRow(BigDecimal workHours) {
    }

    /** 假种规则行 (V200: unit 1天/2小时, hasBalance 额度种, minMinutes 最小申请单位; name 文案用) */
    record LeaveTypeRuleRow(String name, Integer unit, Boolean hasBalance, Integer minMinutes,
            String ext) {
    }

    /** 员工基信息行 (婚假资格: 入职日/性别 0女1男/生日; sys_user 桥, 查无 null) */
    record EmployeeBaseRow(LocalDate hireDate, Integer sex, LocalDate birthday) {
    }

    /**
     * 员工 (按 sys_user id) 在册组的班次工时 (单行; 无组/未挂班次 null —— 折算侧兜 8h/天)。
     * 排班制组 (attendance_type=2) 刀4 排班矩阵落地前同读挂接班次工时 (降级备案口径)。
     */
    @Select("""
        select s.work_hours as workHours
          from hros_employee e
          join hros_att_group_member m on m.employee_id = e.id and m.deleted = false
          join hros_att_group g on g.id = m.group_id and g.deleted = false
          join hros_att_shift s on s.id = g.shift_id and s.deleted = false
         where e.deleted = false and e.sys_user_id = #{sysUserId}
         limit 1
        """)
    ShiftHoursRow shiftHoursOf(@Param(ApprovalConstants.SYS_USER_ID) Long sysUserId);

    /**
     * 员工 (按 sys_user id) 在册考勤组类型 (G13 固定班禁调换班申请闸; 1固定/2排班/100弹性/98不打卡)。
     * 无组/组已删 = null (由调用方按各类型闸自行裁定)。
     */
    @Select("""
        select g.attendance_type
          from hros_employee e
          join hros_att_group_member m on m.employee_id = e.id and m.deleted = false
          join hros_att_group g on g.id = m.group_id and g.deleted = false
         where e.deleted = false and e.sys_user_id = #{sysUserId}
         limit 1
        """)
    Integer attendanceTypeOf(@Param(ApprovalConstants.SYS_USER_ID) Long sysUserId);

    /** 假期类型控件值闸 (控件化刀1: 绑定 hros_leave_type 存在性; code 全值域 1~14, 不闸启用位) */
    @Select("""
        select exists(select 1 from hros_leave_type where deleted = false and code = #{code})
        """)
    boolean leaveTypeExists(@Param(ApprovalConstants.LEAVE_TYPE_CODE) int code);

    /** 假种规则行 (启用行; 查无/停用 = null → 校验跳过; V208 带规则参数 ext) */
    @Select("""
        select name, unit, has_balance as hasBalance, min_minutes as minMinutes, ext
          from hros_leave_type
         where deleted = false and enabled = true and code = #{code}
         limit 1
        """)
    LeaveTypeRuleRow leaveTypeRuleOf(@Param(ApprovalConstants.LEAVE_TYPE_CODE) int code);

    /** 员工基信息 (婚假资格闸; 查无 null) */
    @Select("""
        select e.hire_date as hireDate, e.sex, e.birthday
          from hros_employee e
         where e.deleted = false and e.sys_user_id = #{sysUserId}
         limit 1
        """)
    EmployeeBaseRow employeeBaseOf(@Param(ApprovalConstants.SYS_USER_ID) Long sysUserId);

    /**
     * 同申请人同假种在途+已批单数 (资格型「仅一次」闸; excludeFormId 排除当前单, 0 传不排)。
     * 状态 1 审批中 / 2 已通过 (ApprovalStatusEnum), 3 驳回/4 撤销不复活不计。
     */
    @Select("""
        select count(*)
          from hros_approval_form f
         where f.deleted = false
           and f.applicant_user_id = #{sysUserId}
           and f.form_type = 9
           and f.leave_type = #{leaveType}
           and f.status in (1, 2)
           and ((#{excludeFormId}::bigint is null) or f.id <> #{excludeFormId}::bigint)
        """)
    long leaveFormCountOf(@Param(ApprovalConstants.SYS_USER_ID) Long sysUserId,
            @Param(ApprovalAttendanceRuleTexts.LEAVE_TYPE) int leaveType,
            @Param("excludeFormId") Long excludeFormId);

    /** 同月同假种已批+在途自然日合计 (产检假月度上限闸; excludeFormId 排除当前单) */
    @Select("""
        select coalesce(sum(coalesce(f.end_date, f.start_date) - f.start_date + 1), 0)
          from hros_approval_form f
         where f.deleted = false
           and f.applicant_user_id = #{sysUserId}
           and f.form_type = 9
           and f.leave_type = #{leaveType}
           and f.status in (1, 2)
           and ((#{excludeFormId}::bigint is null) or f.id <> #{excludeFormId}::bigint)
           and date_trunc('month', f.start_date) = date_trunc('month', #{monthStart}::date)
        """)
    BigDecimal leaveDaysOfMonth(@Param(ApprovalConstants.SYS_USER_ID) Long sysUserId,
            @Param(ApprovalAttendanceRuleTexts.LEAVE_TYPE) int leaveType,
            @Param("monthStart") LocalDate monthStart,
            @Param("excludeFormId") Long excludeFormId);

    /** 同去世日期丧假在途+已批单数 (丧假「一次用完」闸; ext JSONB 键 deathDate 同值判重) */
    @Select("""
        select count(*)
          from hros_approval_form f
         where f.deleted = false
           and f.applicant_user_id = #{sysUserId}
           and f.form_type = 9
           and f.leave_type = #{leaveType}
           and f.status in (1, 2)
           and ((#{excludeFormId}::bigint is null) or f.id <> #{excludeFormId}::bigint)
           and f.ext ->> 'deathDate' = #{deathDate}
        """)
    long bereavementCountOf(@Param(ApprovalConstants.SYS_USER_ID) Long sysUserId,
            @Param(ApprovalAttendanceRuleTexts.LEAVE_TYPE) int leaveType,
            @Param("deathDate") String deathDate,
            @Param("excludeFormId") Long excludeFormId);

    /** 补卡月度计数 (考勤闭环测试刀: 发起月度上限闸; ext.workDate 前 7 位 yyyy-MM 归月, 无值行不计数) */
    @Select("""
        select count(*)
          from hros_approval_form f
         where f.deleted = false
           and f.applicant_user_id = #{sysUserId}
           and f.form_type = 13
           and f.status in (1, 2)
           and ((#{notThisId}::bigint is null) or f.id <> #{notThisId}::bigint)
           and substring(f.ext ->> 'workDate' from 1 for 7) = #{yearMonth}
        """)
    int patchCardCountOfMonth(@Param(ApprovalConstants.SYS_USER_ID) Long sysUserId,
            @Param("yearMonth") String yearMonth,
            @Param("notThisId") Long notThisId);
}
