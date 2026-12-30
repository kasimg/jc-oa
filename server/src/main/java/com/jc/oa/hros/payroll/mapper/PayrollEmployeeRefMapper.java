package com.jc.oa.hros.payroll.mapper;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * hros_employee 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 +
 * 写死 deleted 过滤, 禁写; 照 AttendanceEmployeeRefMapper 先例, 不改 personnel 域代码)。
 * 薪酬域消费四处:
 * ⓪ 刀2 薪资档案/结算的员工信息列与入职日校验 (hire_date/formal_dt 随投影带回);
 * ⓪2 刀3 津补贴按岗位匹配 (position_id 随投影带回);
 * ① 组员行的姓名拼列 (维表反查 = 全量单查 + Java 拼, 沙箱演示量级);
 * ② 按部门圈定展开在册成员 (work_status≠4 口径在 Java 侧, 状态列随投影带回);
 * ③ 门户自助「我的工资条」经 sys_user_id 桥接列反查本人员工 id (V121 身份闸,
 *    照考勤 AttendanceEmployeeRefMapper 先例)。
 * 禁注入 personnel 域 mapper/entity。
 */
@Mapper
public interface PayrollEmployeeRefMapper {

    /** 员工投影行 (id/姓名/部门/在职状态 + 入职/转正日期 + 岗位 + 工资卡; 刀6 银行代发消费) */
    record EmployeeRow(long employeeId, String empName, Long departmentId, int workStatus,
            LocalDate hireDate, LocalDate formalDate, Long positionId,
            String wageCardNo, String bankName) {
    }

    /**
     * 全部未删员工 (沙箱演示量级 = 个位数, 全量单查一次拼 Map, 同考勤口径; 禁写, 只读)。
     */
    @Select("""
        select id as employee_id, emp_name, department_id, work_status,
               hire_date as hire_date, formal_dt as formal_date, position_id as position_id,
               wage_card_no as wage_card_no, bank_name as bank_name
        from hros_employee
        where deleted = false
        """)
    List<EmployeeRow> activeEmployees();

    /**
     * 按登录账号 id 反查绑定员工 id (门户自助「我的工资条」身份闸单源, V108 桥接列;
     * 可空语义方法: null = 该账号未绑定员工档案, 调用方折 SAL-1052)。桥接列理论上账号唯一,
     * 脏数据兜底取 id 最小一行 (order by + limit 1, 照 AttendanceEmployeeRefMapper
     * .findBySysUserId 形态; 禁写, 只读)。
     */
    @Select("""
        select id
        from hros_employee
        where deleted = false and sys_user_id = #{sysUserId}
        order by id
        limit 1
        """)
    Long findEmployeeIdBySysUserId(long sysUserId);

    /**
     * 员工 id 集 → 已绑定账号 id 投影 (工资条站内信收件集; 未绑定桥接列的员工无自助资格,
     * 由调用方静默跳过不入收件集, 照考勤月度确认通知口径; 禁写, 只读)。
     */
    @Select("""
        select id as employee_id, sys_user_id as sys_user_id
        from hros_employee
        where deleted = false and sys_user_id is not null
        """)
    List<EmployeeUserRow> employeeUserRows();

    /** 员工×账号桥接行 (站内信收件集投影) */
    record EmployeeUserRow(long employeeId, long sysUserId) {
    }

    /**
     * 员工→登录名只读投影 (导出账号列; hros_employee.sys_user_id 桥 sys_user.username,
     * 写死未删过滤, 只读)。未绑定账号的员工不在结果集, 导出列折空串。
     */
    @Select("""
        select e.id as employee_id, u.username as username
        from hros_employee e
        join sys_user u on u.id = e.sys_user_id
        where e.deleted = false and e.sys_user_id is not null and u.deleted = false
        """)
    List<EmployeeLoginRow> employeeLoginRows();

    /** 员工×登录名投影行 (导出账号列) */
    record EmployeeLoginRow(long employeeId, String username) {
    }

    /** 基地薪酬花名册/定薪导入投影行 (含工号 emp_no) */
    record BaseEmpRow(long employeeId, String empNo, String empName, Long departmentId, int workStatus,
            LocalDate hireDate, LocalDate formalDate) {
    }

    @Select("""
        select id as employee_id, emp_no, emp_name, department_id, work_status,
               hire_date as hire_date, formal_dt as formal_date
        from hros_employee
        where deleted = false
        order by id
        """)
    List<BaseEmpRow> baseEmployees();
}
