package com.jc.oa.hros.adminass.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * hros_employee 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 +
 * 写死 deleted 过滤, 禁写; 照 PayrollEmployeeRefMapper 先例, 不改 personnel 域代码)。
 * 行政域消费两处: ① 列表行领用人名拼列 (维表反查 = 全量单查 + Java 拼, 沙箱演示量级);
 * ② 领用时员工存在性守卫 (ADM-1004)。禁注入 personnel 域 mapper/entity。
 */
@Mapper
public interface AdminAssetEmployeeRefMapper {

    /** 员工投影行 (id/姓名; 行政域只消费这两列) */
    record EmployeeRow(long employeeId, String empName) {
    }

    /** 全部未删员工 (沙箱演示量级 = 全量单查一次拼 Map, 同薪酬口径; 禁写, 只读) */
    @Select("""
        select id as employee_id, emp_name
        from hros_employee
        where deleted = false
        """)
    List<EmployeeRow> activeEmployees();

    /**
     * 按员工 id 反查姓名 (可空语义方法: null = 不存在/已删, 调用方折 ADM-1004; 禁写, 只读)。
     */
    @Select("""
        select emp_name
        from hros_employee
        where deleted = false and id = #{employeeId}
        """)
    String findEmpNameById(long employeeId);
}
