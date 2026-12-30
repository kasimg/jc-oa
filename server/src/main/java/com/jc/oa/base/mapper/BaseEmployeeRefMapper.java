package com.jc.oa.base.mapper;

import com.jc.oa.base.BaseConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * hros_employee 只读反查投影 (红线 D19b; 照 PayrollEmployeeRefMapper 先例,
 * 禁注入 personnel 域 mapper/entity)。
 * 基地域消费: ①成员候选与负责人有效性 (work_status ∈ 1/2/3 在职口径);
 * ②登录账号 → 员工桥接 (sys_user_id, 任务负责人/成员当事人闸);
 * ③报表按部门圈员工 (挂靠基地判定)。
 */
@Mapper
public interface BaseEmployeeRefMapper {

    /** 员工投影行 (id/姓名/部门/在职状态 + 账号桥接) */
    record EmployeeRow(long employeeId, String empName, Long departmentId, int workStatus,
            Long sysUserId) {
    }

    /** 全部未删员工 (沙箱演示量级全量单查内存折叠, 同 Payroll 口径; 禁写) */
    @Select("""
        select id as employee_id, emp_name, department_id, work_status, sys_user_id
        from hros_employee
        where deleted = false
        """)
    List<EmployeeRow> activeEmployees();

    /** 登录账号 id → 员工 id (当事人闸单源; 可空语义: null = 未绑定员工档案; 禁写) */
    @Select("""
        select id
        from hros_employee
        where deleted = false and sys_user_id = #{sysUserId}
        order by id
        limit 1
        """)
    Long findEmployeeIdBySysUserId(@Param(BaseConstants.PARAM_SYS_USER_ID) long sysUserId);
}
