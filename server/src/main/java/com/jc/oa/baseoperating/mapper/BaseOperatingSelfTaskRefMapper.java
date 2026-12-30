package com.jc.oa.baseoperating.mapper;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.OperatingTaskRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskDailyRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskMemberRow;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 员工自助：本人基地经营任务只读投影 (红线 19b: 禁写，全表过滤 deleted = false；不叠加组织子树过滤)。
 */
@Mapper
public interface BaseOperatingSelfTaskRefMapper {

    /** 本人日报修改留痕索引行 (无 SQL 聚合，供 Java 侧计数) */
    record SelfDailyEditLogKeyRow(long taskId, LocalDate reportDate) {
    }

    /** 查询本人曾参与或当前在册的全部基地经营任务 (含已退出/已结束历史任务) */
    @Select("""
            select t.id, t.project_id as projectId, p.code as projectCode, p.name as projectName,
                   t.base_id as baseId, b.name as baseName,
                   t.pricing_detail_id as pricingDetailId, t.title, t.status,
                   t.data_type as dataType, t.unit, t.stage,
                   t.est_qty as estQty, t.calc_perf as calcPerf,
                   t.leader_emp_id as leaderEmpId, t.leader_name as leaderName,
                   t.remark, t.created_at as createdAt
              from base_task t
              join base_info b on b.id = t.base_id and b.deleted = false
              join prj_project p on p.id = t.project_id and p.deleted = false
             where t.deleted = false
               and t.task_type = 'OPERATING'
               and exists (
                     select 1 from base_task_member m
                      where m.task_id = t.id
                        and m.emp_id = #{empId}
                        and m.deleted = false)
             order by (case when t.status = 1 then 0 else 1 end) asc, t.id desc
            """)
    List<OperatingTaskRow> myOperatingTasks(@Param(BaseOperatingConstants.PARAM_EMP_ID) long empId);

    /** 查询本人全部基地任务成员关系 (含已退出) */
    @Select("""
            select id, task_id as taskId, emp_id as empId, emp_name as empName,
                   join_date as joinDate, quit_date as quitDate
              from base_task_member
             where emp_id = #{empId}
               and deleted = false
            """)
    List<TaskMemberRow> myTaskMemberships(@Param(BaseOperatingConstants.PARAM_EMP_ID) long empId);

    /** 查询本人在指定日期区间内的全部日报行 (只含本人) */
    @Select("""
            select id, task_id as taskId, emp_id as empId, emp_name as empName,
                   report_date as reportDate, qty
              from base_task_daily
             where emp_id = #{empId}
               and deleted = false
               and report_date >= #{fromDate}
               and report_date <= #{toDate}
             order by report_date asc, task_id asc
            """)
    List<TaskDailyRow> myTaskDailies(@Param(BaseOperatingConstants.PARAM_EMP_ID) long empId,
            @Param(BaseOperatingConstants.PARAM_FROM) LocalDate fromDate,
            @Param(BaseOperatingConstants.PARAM_TO) LocalDate toDate);

    /** 查询本人在指定日期区间内的日报修改记录键 (只含本人，无 SQL 聚合) */
    @Select("""
            select task_id as taskId, report_date as reportDate
              from base_task_daily_log
             where emp_id = #{empId}
               and report_date >= #{fromDate}
               and report_date <= #{toDate}
            """)
    List<SelfDailyEditLogKeyRow> myTaskDailyEditLogKeys(@Param(BaseOperatingConstants.PARAM_EMP_ID) long empId,
            @Param(BaseOperatingConstants.PARAM_FROM) LocalDate fromDate,
            @Param(BaseOperatingConstants.PARAM_TO) LocalDate toDate);
}
