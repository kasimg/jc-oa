package com.jc.oa.base.mapper;

import com.jc.oa.base.BaseConstants;
import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * hros_att_monthly 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 +
 * 写死 deleted 过滤, 禁写; 照 PayrollTaskRefMapper 先例, 不改 attendance 域代码)。
 * 基地域消费: 点结对账「考勤出勤 vs 填报天数」对照列 (定案 8) —— 出勤天数 = 月报
 * attend_days (状态 1/2/3/4 天数), 查无月报行 = 该人该月未落档/未生成, 调用方显式可空。
 */
@Mapper
public interface BaseAttendanceRefMapper {

    /** 考勤月报投影行 (attend_days 可空列原样; V332 起小数) */
    record MonthlyRow(long employeeId, int statYear, int statMonth, BigDecimal attendDays) {
    }

    /** 活跃基地考勤组成员投影行 (改绑组织节点校验用，纯投影禁聚合) */
    record ActiveGroupMemberRow(long groupId, String groupName, long employeeId,
            String empName, Long departmentId) {
    }

    /** 指定月份全部员工月报行 (沙箱演示量级全量单查 Java 折叠, 同 Payroll 口径; 禁写, 只读) */
    @Select("""
            select employee_id, stat_year, stat_month, attend_days
              from hros_att_monthly
             where deleted = false and stat_year = #{year} and stat_month = #{month}
            """)
    List<MonthlyRow> monthlyRows(@Param(BaseConstants.PARAM_YEAR) int year,
            @Param(BaseConstants.PARAM_MONTH) int month);

    /** 指定基地名下活跃考勤组的在挂成员投影（改绑组织节点前拦截校验，禁聚合） */
    @Select("""
            select g.id as group_id, g.name as group_name,
                   m.employee_id, e.emp_name, e.department_id
              from hros_att_group g
              join hros_att_group_member m on m.group_id = g.id and m.deleted = false
              join hros_employee e on e.id = m.employee_id and e.deleted = false
             where g.deleted = false
               and g.enabled = true
               and g.base_id = #{baseId}
            """)
    List<ActiveGroupMemberRow> activeBaseGroupMembers(@Param(BaseConstants.PARAM_BASE_ID) long baseId);
}
