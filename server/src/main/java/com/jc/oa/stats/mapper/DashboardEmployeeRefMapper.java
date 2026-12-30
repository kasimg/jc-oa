package com.jc.oa.stats.mapper;

import com.jc.oa.stats.DashboardConstants;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * hros_employee / hros_employee_leave 只读聚合投影 (stats 报表域法定跨域只读 —— 红线 D19b 统计集中 stats,
 * 跨域读免登记; 一条 SQL, 禁 Java 内存拼大表; 照 PayrollEmployeeRefMapper 先例写死 deleted 过滤、禁写)。
 * 仪表盘域消费: 在职状态分布 / 部门人数分布 / 用工性质分布 / 近 N 月入职(hire_date)·离职
 * (hros_employee_leave confirm_status=1 leave_date) 趋势。列名 snake_case → 投影 record
 * 驼峰靠 map-underscore-to-camel-case (application.yml)。
 */
@Mapper
public interface DashboardEmployeeRefMapper {

    /** 在职状态分布行 (work_status → 未删人数; SQL 按码全档分组, 出行档由统计用状态清单五档裁, -2 行不展示) */
    record StatusCountRow(int workStatus, long cnt) {
    }

    /** 部门人数分布行 (department_id + 部门名 LEFT JOIN 投影 + 在职人数; 无在职成员的部门不出行) */
    record DeptCountRow(Long departmentId, String deptName, long cnt) {
    }

    /** 用工性质分布行 (work_type → 未删在职人数; 0/1/2/3/4 全档) */
    record WorkTypeCountRow(int workType, long cnt) {
    }

    /** 趋势月桶行 (to_char 月键 + 计数; 入职/离职共用) */
    record TrendMonthRow(String trendMonth, long cnt) {
    }

    /** 按在职状态全档计数 (未删行; 与 personnel/employee-stats 同口径, 本域独立复算不跨域注入) */
    @Select("""
        select work_status, count(*) as cnt
        from hros_employee
        where deleted = false
        group by work_status
        """)
    List<StatusCountRow> countByStatus();

    /**
     * 部门在职人数分布 (在职口径 = work_status ∈ ONJOB 三档; LEFT JOIN hros_department 只取部门名投影,
     * 未挂部门或部门已删折空名)。按人数降序、部门 id 升序稳定出序。
     */
    @Select("""
        select e.department_id, d.name as dept_name, count(*) as cnt
        from hros_employee e
        left join hros_department d on d.id = e.department_id and d.deleted = false
        where e.deleted = false
          and e.work_status between #{workStatusMin} and #{workStatusMax}
        group by e.department_id, d.name
        order by count(*) desc, e.department_id asc
        """)
    List<DeptCountRow> deptDistribution(@Param(DashboardConstants.WORK_STATUS_MIN) int workStatusMin,
            @Param(DashboardConstants.WORK_STATUS_MAX) int workStatusMax);

    /** 在职用工性质分布 (在职口径同上; work_type 为空的存量行不出行, service 按枚举补 0) */
    @Select("""
        select work_type, count(*) as cnt
        from hros_employee
        where deleted = false
          and work_status between #{workStatusMin} and #{workStatusMax}
          and work_type is not null
        group by work_type
        """)
    List<WorkTypeCountRow> workTypeDistribution(
            @Param(DashboardConstants.WORK_STATUS_MIN) int workStatusMin,
            @Param(DashboardConstants.WORK_STATUS_MAX) int workStatusMax);

    /** 窗口内按入职月分组计数 (hire_date 非空且落在 [monthStart,monthEnd]; 空月由 service 补 0) */
    @Select("""
        select to_char(hire_date, 'YYYY-MM') as trend_month, count(*) as cnt
        from hros_employee
        where deleted = false
          and hire_date is not null
          and hire_date between #{monthStart} and #{monthEnd}
        group by trend_month
        """)
    List<TrendMonthRow> hiresByMonth(@Param(DashboardConstants.MONTH_START) LocalDate monthStart,
            @Param(DashboardConstants.MONTH_END) LocalDate monthEnd);

    /** 窗口内按离职月分组计数 (仅已确认单 confirm_status 由服务层传入=PersonnelConstants 口径;
     *  leave_date 落在 [monthStart,monthEnd]) */
    @Select("""
        select to_char(lv.leave_date, 'YYYY-MM') as trend_month, count(*) as cnt
        from hros_employee_leave lv
        where lv.deleted = false
          and lv.confirm_status = #{confirmStatus}
          and lv.leave_date between #{monthStart} and #{monthEnd}
        group by trend_month
        """)
    List<TrendMonthRow> leavesByMonth(@Param(DashboardConstants.CONFIRM_STATUS) int confirmStatus,
            @Param(DashboardConstants.MONTH_START) LocalDate monthStart,
            @Param(DashboardConstants.MONTH_END) LocalDate monthEnd);
}
