package com.jc.oa.hros.attendance.mapper;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * hros_employee 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 +
 * 写死 deleted 过滤, 禁写; 照 ApprovalUserRefMapper 先例)。考勤域消费四个:
 * ① 成员/流水/日汇总行的人名拼列 (维表反查 = 全量单查 + Java 拼, 沙箱演示量级);
 * ② 组圈定部门展开在册成员 (work_status<>4 口径在 Java 侧, 状态列已随投影带回);
 * ③ 日结「已批假单冲抵」经 sys_user_id 桥接列反查申请人账号 (V108 桥接列,
 *    为空 = 该员工无账号, 联动静默不冲抵);
 * ④ 日结在职区间截断 (V199 G7/B11): hire_date 起、已确认离职单 leave_date 止, 区间外不生成日结行
 *    (应出勤天数随之按在职截断) —— 离职口径 K 型收编后由人事域
 *    {@link com.jc.oa.hros.personnel.service.PersonnelLeaveDateQuery} 窗口出数,
 *    本 mapper 只出纯投影 ({@link EmployeeBaseRow}), 合并归 AttendanceEmployeeSource。
 * 原两条语句的「已确认离职日」相关子查询已随 K 型收编迁人事域 (本 mapper 语句无聚合, 闸形吸收免登记)。
 * EmployeeRow = 合并后行 (二十多个消费文件类型不动); 禁注入 personnel 域 mapper/entity。
 */
@Mapper
public interface AttendanceEmployeeRefMapper {

    /** 员工投影行 (id/姓名/部门/在职状态/账号桥接/入职日/最后工作日; 两日期可空 = 不截断) */
    record EmployeeRow(long employeeId, String empName, Long departmentId,
            int workStatus, Long sysUserId, LocalDate hireDate, LocalDate leaveDate) {
    }

    /** 员工基础投影行 (纯投影, 不带离职口径; leaveDate 由 AttendanceEmployeeSource 经人事窗口补) */
    record EmployeeBaseRow(long employeeId, String empName, Long departmentId,
            int workStatus, Long sysUserId, LocalDate hireDate) {
    }

    /**
     * 全部未删员工基础投影 (沙箱演示量级 = 个位数, 全量单查一次拼 Map,
     * 同审批域 sys_user 口径; 禁写, 只读)。
     */
    @Select("""
        select e.id as employee_id, e.emp_name, e.department_id, e.work_status, e.sys_user_id,
               e.hire_date
        from hros_employee e
        where e.deleted = false
        """)
    List<EmployeeBaseRow> employeeBaseRows();

    /**
     * 按登录账号 id 反查绑定员工基础行 (门户自助身份闸单源, V108 桥接列; 可空语义方法:
     * null = 该账号未绑定员工档案, 调用方折 ATT-1040)。桥接列理论上账号唯一,
     * 脏数据兜底取 id 最小一行 (order by + limit 1)。
     */
    @Select("""
        select e.id as employee_id, e.emp_name, e.department_id, e.work_status, e.sys_user_id,
               e.hire_date
        from hros_employee e
        where e.deleted = false and e.sys_user_id = #{sysUserId}
        order by e.id
        limit 1
        """)
    EmployeeBaseRow employeeBaseBySysUserId(long sysUserId);
}
