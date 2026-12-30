package com.jc.oa.baseoperating.mapper;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * hros_employee 与 hros_position 只读投影（红线 19b 跨域只读走消费域 *RefMapper）。
 */
@Mapper
public interface BaseOperatingEmpRefMapper {

    /** 员工投影行（不含任何薪酬字段） */
    record EmpRow(long employeeId, String empNo, String empName, Long departmentId,
            Long positionId, int workStatus, LocalDate hireDate, Long sysUserId) {
    }

    /** 岗位投影行 */
    record PositionRow(long id, String name) {
    }

    /** 全部未删员工 */
    @Select("""
        select id as employee_id, emp_no, emp_name, department_id, position_id,
               work_status, hire_date, sys_user_id
          from hros_employee
         where deleted = false
         order by id
        """)
    List<EmpRow> allEmployees();

    /** 全部未删岗位 */
    @Select("""
        select id, name
          from hros_position
         where deleted = false
        """)
    List<PositionRow> allPositions();
}
