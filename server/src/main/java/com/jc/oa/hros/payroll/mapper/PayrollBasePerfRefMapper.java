package com.jc.oa.hros.payroll.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地项目绩效跨领域只读投影 (红线 19b: *RefMapper 禁写、禁 SQL 聚合, 只拉基础投影行在 Java 归集).
 */
@Mapper
public interface PayrollBasePerfRefMapper {

    String PARAM_BASE_ID = "baseId";
    String PARAM_DETAIL_ID = "detailId";
    String PARAM_YM = "ym";
    String PARAM_START = "monthStart";
    String PARAM_END = "monthEnd";
    String PARAM_IDS = "ids";

    /** 已挂载或引用的项目执行计价明细投影 */
    record PricingDetailRow(long pricingDetailId, long projectId, String projectCode, String projectName,
            String stage, String dataType, String unit, String queue, boolean disabled,
            BigDecimal baseApPrice) {
    }

    /** 基地经营计绩效任务投影 */
    record OperatingPerfTaskRow(long id, long projectId, String projectCode, String projectName,
            long baseId, Long pricingDetailId, String title, Integer status,
            String dataType, String unit, String stage, boolean calcPerf) {
    }

    /** 生效中量结版本投影 */
    record ActiveSettleRow(long settleId, long taskId, String ym, int versionNo, String status,
            BigDecimal totalQty, String settledName, LocalDateTime settledAt) {
    }

    /** 生效中量结逐人逐日原始产量投影 */
    record SettleDailyRow(long settleId, long taskId, Long pricingDetailId, long empId, String empName,
            LocalDate reportDate, BigDecimal qty) {
    }

    /** 任务原始日报行投影 (用于检测未量结/已解锁且 qty > 0 的计绩效任务) */
    record TaskDailyRow(long taskId, Long pricingDetailId, long empId, String empName,
            LocalDate reportDate, BigDecimal qty) {
    }

    @Select("""
        select d.id as pricing_detail_id, d.project_id, p.code as project_code, p.name as project_name,
               coalesce(nullif(d.stage, ''), pl.stage) as stage,
               d.data_type, d.unit, d.queue, coalesce(d.disabled, false) as disabled,
               pb.ap_price as base_ap_price
          from prj_pricing_base pb
          join prj_pricing d on d.id = pb.execution_detail_id and d.deleted = false
          join prj_project p on p.id = d.project_id and p.deleted = false
          left join prj_pricing_line pl on pl.id = d.parent_line_id and pl.deleted = false
         where pb.base_id = #{baseId}
           and pb.deleted = false
           and d.supplier_id is null
         order by p.id desc, d.sort_no asc, d.id asc
        """)
    List<PricingDetailRow> mountedPricingDetails(@Param(PARAM_BASE_ID) long baseId);

    @Select("""
        select d.id as pricing_detail_id, d.project_id, p.code as project_code, p.name as project_name,
               coalesce(nullif(d.stage, ''), pl.stage) as stage,
               d.data_type, d.unit, d.queue, coalesce(d.disabled, false) as disabled,
               null::numeric as base_ap_price
          from prj_pricing d
          join prj_project p on p.id = d.project_id and p.deleted = false
          left join prj_pricing_line pl on pl.id = d.parent_line_id and pl.deleted = false
         where d.id = #{detailId}
           and d.deleted = false
           and d.supplier_id is null
        """)
    PricingDetailRow findPricingDetail(@Param(PARAM_DETAIL_ID) long detailId);

    @Select("""
        <script>
        select d.id as pricing_detail_id, d.project_id, p.code as project_code, p.name as project_name,
               coalesce(nullif(d.stage, ''), pl.stage) as stage,
               d.data_type, d.unit, d.queue, coalesce(d.disabled, false) as disabled,
               null::numeric as base_ap_price
          from prj_pricing d
          join prj_project p on p.id = d.project_id and p.deleted = false
          left join prj_pricing_line pl on pl.id = d.parent_line_id and pl.deleted = false
         where d.deleted = false
           and d.supplier_id is null
           and d.id in
           <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        </script>
        """)
    List<PricingDetailRow> pricingDetailsByIds(@Param(PARAM_IDS) Collection<Long> ids);

    @Select("""
        select id from prj_pricing_base
         where base_id = #{baseId} and execution_detail_id = #{detailId} and deleted = false
         limit 1
        """)
    Long findMountedId(@Param(PARAM_BASE_ID) long baseId, @Param(PARAM_DETAIL_ID) long detailId);

    @Select("""
        select id from base_task
         where base_id = #{baseId} and pricing_detail_id = #{detailId}
           and task_type = 'OPERATING' and deleted = false
         limit 1
        """)
    Long findBaseTaskIdByDetail(@Param(PARAM_BASE_ID) long baseId, @Param(PARAM_DETAIL_ID) long detailId);

    @Select("""
        select t.id, t.project_id, p.code as project_code, p.name as project_name,
               t.base_id, t.pricing_detail_id, t.title, t.status,
               t.data_type, t.unit, t.stage, t.calc_perf
          from base_task t
          join prj_project p on p.id = t.project_id and p.deleted = false
         where t.deleted = false
           and t.task_type = 'OPERATING'
           and t.calc_perf = true
           and t.base_id = #{baseId}
         order by t.id asc
        """)
    List<OperatingPerfTaskRow> operatingPerfTasks(@Param(PARAM_BASE_ID) long baseId);

    @Select("""
        select s.id as settle_id, s.task_id, s.ym, s.version_no, s.status,
               s.total_qty, s.settled_name, s.settled_at
          from base_op_task_settle s
          join base_task t on t.id = s.task_id and t.deleted = false
         where s.deleted = false
           and s.status = 'ACTIVE'
           and s.ym = #{ym}
           and t.task_type = 'OPERATING'
           and t.calc_perf = true
           and t.base_id = #{baseId}
         order by s.task_id asc
        """)
    List<ActiveSettleRow> activeTaskSettles(@Param(PARAM_BASE_ID) long baseId, @Param(PARAM_YM) String ym);

    @Select("""
        select d.settle_id, d.task_id, t.pricing_detail_id, d.emp_id, d.emp_name,
               d.report_date, d.qty
          from base_op_task_settle_daily d
          join base_op_task_settle s on s.id = d.settle_id and s.deleted = false
          join base_task t on t.id = d.task_id and t.deleted = false
         where d.deleted = false
           and s.status = 'ACTIVE'
           and s.ym = #{ym}
           and t.task_type = 'OPERATING'
           and t.calc_perf = true
           and t.base_id = #{baseId}
         order by d.emp_id asc, d.report_date asc, d.task_id asc
        """)
    List<SettleDailyRow> activeTaskSettleDailies(@Param(PARAM_BASE_ID) long baseId, @Param(PARAM_YM) String ym);

    @Select("""
        select d.task_id, t.pricing_detail_id, d.emp_id, d.emp_name,
               d.report_date, d.qty
          from base_task_daily d
          join base_task t on t.id = d.task_id and t.deleted = false
         where d.deleted = false
           and d.report_date >= #{monthStart}
           and d.report_date <= #{monthEnd}
           and t.task_type = 'OPERATING'
           and t.calc_perf = true
           and t.base_id = #{baseId}
         order by d.task_id asc, d.emp_id asc, d.report_date asc
        """)
    List<TaskDailyRow> taskDailiesForBaseMonth(@Param(PARAM_BASE_ID) long baseId,
            @Param(PARAM_START) LocalDate monthStart, @Param(PARAM_END) LocalDate monthEnd);
}
