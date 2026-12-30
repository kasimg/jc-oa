package com.jc.oa.baseoperating.mapper;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地经营任务、考勤对照与量结只读反查投影 (红线 19b: 禁写，全表过滤 deleted = false)。
 */
@Mapper
public interface BaseOperatingTaskRefMapper {

    /** 项目投影行 */
    record ProjectRow(long id, String code, String name, String pm, String pms,
            String members, String bizOwners, String assistants, Integer status) {
    }

    /** 执行计价明细投影行 (含是否已挂载至指定基地) */
    record PricingDetailRow(long id, long projectId, String projectCode, String projectName,
            String stage, String dataType, String unit, String queue,
            boolean disabled, boolean mountedToBase, BigDecimal baseApPrice) {
    }

    /** 基地经营任务行投影 */
    record OperatingTaskRow(long id, long projectId, String projectCode, String projectName,
            long baseId, String baseName, Long pricingDetailId, String title, int status,
            String dataType, String unit, String stage, BigDecimal estQty,
            boolean calcPerf, Long leaderEmpId, String leaderName, String remark,
            LocalDateTime createdAt) {
    }

    /** 任务成员投影行 */
    record TaskMemberRow(long id, long taskId, long empId, String empName,
            LocalDate joinDate, LocalDate quitDate) {
    }

    /** 任务日报行投影 */
    record TaskDailyRow(long id, long taskId, long empId, String empName,
            LocalDate reportDate, BigDecimal qty) {
    }

    /** 日报修改留痕投影行 */
    record TaskDailyLogRow(long id, long taskId, long empId, String empName,
            LocalDate reportDate, BigDecimal oldQty, BigDecimal newQty,
            boolean selfFlag, String operatorName, LocalDateTime createdAt) {
    }

    /** 日报修改留痕索引行 (无 SQL 聚合，供 Java 侧计数) */
    record DailyEditLogKeyRow(long empId, LocalDate reportDate) {
    }

    /** 在册成员归属任务行 (无 SQL 聚合，供 Java 侧计数) */
    record ActiveMemberTaskRow(long taskId, long empId) {
    }

    @Select("""
            select id, code, name, pm, pms, members, biz_owners as bizOwners, assistants, status
              from prj_project
             where code = #{projectCode} and deleted = false
            """)
    ProjectRow findProjectByCode(@Param(BaseOperatingConstants.PARAM_PROJECT_CODE) String projectCode);

    @Select("""
            select id, code, name, pm, pms, members, biz_owners as bizOwners, assistants, status
              from prj_project
             where id = #{projectId} and deleted = false
            """)
    ProjectRow findProjectById(@Param(BaseOperatingConstants.PARAM_PROJECT_ID) long projectId);

    @Select("""
            select id, code, name, pm, pms, members, biz_owners as bizOwners, assistants, status
              from prj_project
             where deleted = false
             order by id desc
            """)
    List<ProjectRow> allProjects();

    /** 查询已挂载到指定基地的项目执行计价明细 (供基地侧建任务选明细) */
    @Select("""
            select d.id, d.project_id as projectId, p.code as projectCode, p.name as projectName,
                   coalesce(nullif(d.stage, ''), pl.stage) as stage,
                   d.data_type as dataType, d.unit, d.queue,
                   coalesce(d.disabled, false) as disabled,
                   true as mountedToBase,
                   pb.ap_price as baseApPrice
              from prj_pricing_base pb
              join prj_pricing d on d.id = pb.execution_detail_id and d.deleted = false
              join prj_project p on p.id = d.project_id and p.deleted = false
              left join prj_pricing_line pl on pl.id = d.parent_line_id and pl.deleted = false
             where pb.base_id = #{baseId}
               and pb.deleted = false
               and d.supplier_id is null
               and coalesce(d.disabled, false) = false
             order by p.id desc, d.sort_no asc, d.id asc
            """)
    List<PricingDetailRow> mountedDetailsForBase(@Param(BaseOperatingConstants.PARAM_BASE_ID) long baseId);

    /** 查询指定项目的全部执行计价明细 (含是否挂载到指定基地标记，供项目侧建任务使用) */
    @Select("""
            select d.id, d.project_id as projectId, p.code as projectCode, p.name as projectName,
                   coalesce(nullif(d.stage, ''), pl.stage) as stage,
                   d.data_type as dataType, d.unit, d.queue,
                   coalesce(d.disabled, false) as disabled,
                   (pb.id is not null) as mountedToBase,
                   pb.ap_price as baseApPrice
              from prj_pricing d
              join prj_project p on p.id = d.project_id and p.deleted = false
              left join prj_pricing_line pl on pl.id = d.parent_line_id and pl.deleted = false
              left join prj_pricing_base pb on pb.execution_detail_id = d.id
                   and pb.base_id = #{baseId} and pb.deleted = false
             where d.project_id = #{projectId}
               and d.deleted = false
               and d.supplier_id is null
               and coalesce(d.disabled, false) = false
             order by d.sort_no asc, d.id asc
            """)
    List<PricingDetailRow> projectExecutionDetails(@Param(BaseOperatingConstants.PARAM_PROJECT_ID) long projectId,
            @Param(BaseOperatingConstants.PARAM_BASE_ID) Long baseId);

    /** 查询单个执行计价明细 */
    @Select("""
            select d.id, d.project_id as projectId, p.code as projectCode, p.name as projectName,
                   coalesce(nullif(d.stage, ''), pl.stage) as stage,
                   d.data_type as dataType, d.unit, d.queue,
                   coalesce(d.disabled, false) as disabled,
                   (pb.id is not null) as mountedToBase,
                   pb.ap_price as baseApPrice
              from prj_pricing d
              join prj_project p on p.id = d.project_id and p.deleted = false
              left join prj_pricing_line pl on pl.id = d.parent_line_id and pl.deleted = false
              left join prj_pricing_base pb on pb.execution_detail_id = d.id
                   and pb.base_id = #{baseId} and pb.deleted = false
             where d.id = #{id}
               and d.deleted = false
               and d.supplier_id is null
            """)
    PricingDetailRow findExecutionDetail(@Param(BaseOperatingConstants.PARAM_ID) long detailId,
            @Param(BaseOperatingConstants.PARAM_BASE_ID) Long baseId);

    /** 查询基地经营任务列表 */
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
               and (cast(#{baseId} as bigint) is null or t.base_id = #{baseId})
               and (cast(#{projectId} as bigint) is null or t.project_id = #{projectId})
               and (cast(#{status} as smallint) is null or t.status = #{status})
               and (cast(#{kw} as text) is null
                    or t.title ilike '%' || #{kw} || '%'
                    or p.name ilike '%' || #{kw} || '%'
                    or p.code ilike '%' || #{kw} || '%'
                    or coalesce(t.leader_name, '') ilike '%' || #{kw} || '%')
             order by t.id desc
            """)
    List<OperatingTaskRow> searchOperatingTasks(@Param(BaseOperatingConstants.PARAM_BASE_ID) Long baseId,
            @Param(BaseOperatingConstants.PARAM_PROJECT_ID) Long projectId,
            @Param(BaseOperatingConstants.PARAM_STATUS) Integer status,
            @Param("kw") String kw);

    /** 查询单条基地经营任务 */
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
             where t.id = #{taskId}
               and t.deleted = false
               and t.task_type = 'OPERATING'
            """)
    OperatingTaskRow findOperatingTask(@Param(BaseOperatingConstants.PARAM_TASK_ID) long taskId);

    /** 批量查询各任务当前在册成员映射 (只读平铺投影，无聚合) */
    @Select("""
            select task_id as taskId, emp_id as empId
              from base_task_member
             where deleted = false
               and quit_date is null
               and task_id = any(string_to_array(#{taskIdsCsv}, ',')::bigint[])
            """)
    List<ActiveMemberTaskRow> activeMembersByTasks(
            @Param(BaseOperatingConstants.PARAM_TASK_IDS_CSV) String taskIdsCsv);

    /** 任务全部成员行 (含已退出) */
    @Select("""
            select id, task_id as taskId, emp_id as empId, emp_name as empName,
                   join_date as joinDate, quit_date as quitDate
              from base_task_member
             where task_id = #{taskId} and deleted = false
             order by join_date asc, id asc
            """)
    List<TaskMemberRow> taskMembers(@Param(BaseOperatingConstants.PARAM_TASK_ID) long taskId);

    /** 任务指定日期区间内全部日报行 */
    @Select("""
            select id, task_id as taskId, emp_id as empId, emp_name as empName,
                   report_date as reportDate, qty
              from base_task_daily
             where task_id = #{taskId}
               and deleted = false
               and report_date >= #{fromDate}
               and report_date <= #{toDate}
             order by report_date asc, emp_id asc
            """)
    List<TaskDailyRow> taskDailies(@Param(BaseOperatingConstants.PARAM_TASK_ID) long taskId,
            @Param(BaseOperatingConstants.PARAM_FROM) LocalDate fromDate,
            @Param(BaseOperatingConstants.PARAM_TO) LocalDate toDate);

    /** 单人单格日报修改留痕 (按时间升序) */
    @Select("""
            select id, task_id as taskId, emp_id as empId, emp_name as empName,
                   report_date as reportDate, old_qty as oldQty, new_qty as newQty,
                   self_flag as selfFlag, operator_name as operatorName, created_at as createdAt
              from base_task_daily_log
             where task_id = #{taskId}
               and emp_id = #{empId}
               and report_date = #{date}
             order by created_at asc, id asc
            """)
    List<TaskDailyLogRow> taskDailyLogs(@Param(BaseOperatingConstants.PARAM_TASK_ID) long taskId,
            @Param(BaseOperatingConstants.PARAM_EMP_ID) long empId,
            @Param(BaseOperatingConstants.PARAM_DATE) LocalDate date);

    /** 区间内各人各日日报修改记录键 (只读平铺投影，无聚合) */
    @Select("""
            select emp_id as empId, report_date as reportDate
              from base_task_daily_log
             where task_id = #{taskId}
               and report_date >= #{fromDate}
               and report_date <= #{toDate}
            """)
    List<DailyEditLogKeyRow> taskDailyEditLogKeys(@Param(BaseOperatingConstants.PARAM_TASK_ID) long taskId,
            @Param(BaseOperatingConstants.PARAM_FROM) LocalDate fromDate,
            @Param(BaseOperatingConstants.PARAM_TO) LocalDate toDate);
}
