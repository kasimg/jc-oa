package com.jc.oa.baseoperating.mapper;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地内部结算只读反查投影（红线 19b: 禁写、无 SQL 聚合，由 Java 侧汇总参考量）。
 */
@Mapper
public interface BaseOperatingInternalSettleRefMapper {

    /** 已挂载到基地的执行计价明细投影行 */
    record MountedDetailRow(long detailId, long projectId, String projectCode, String projectName,
            long baseId, String baseName, String stage, String dataType, String unit,
            String queue, BigDecimal baseApPrice) {
    }

    /** 基地经营任务日报原始产量行（无 SQL 聚合，含计绩效与不计绩效全部 OPERATING 任务） */
    record OperatingDailyQtyRow(long taskId, long projectId, long baseId, Long pricingDetailId,
            LocalDate reportDate, BigDecimal qty) {
    }

    /** 基地经营任务索引行（无 SQL 聚合，Java 侧统计关联任务数） */
    record OperatingTaskKeyRow(long id, long projectId, long baseId, Long pricingDetailId) {
    }

    /** 查询已挂载到基地/项目的有效执行计价明细 */
    @Select("""
            select d.id as detailId, d.project_id as projectId,
                   p.code as projectCode, p.name as projectName,
                   pb.base_id as baseId, b.name as baseName,
                   coalesce(nullif(d.stage, ''), pl.stage) as stage,
                   d.data_type as dataType, d.unit, d.queue,
                   pb.ap_price as baseApPrice
              from prj_pricing_base pb
              join prj_pricing d on d.id = pb.execution_detail_id and d.deleted = false
              join prj_project p on p.id = d.project_id and p.deleted = false
              join base_info b on b.id = pb.base_id and b.deleted = false
              left join prj_pricing_line pl on pl.id = d.parent_line_id and pl.deleted = false
             where pb.deleted = false
               and d.supplier_id is null
               and coalesce(d.disabled, false) = false
               and (cast(#{projectId} as bigint) is null or pb.project_id = #{projectId})
               and (cast(#{baseId} as bigint) is null or pb.base_id = #{baseId})
             order by p.id desc, pb.base_id asc, d.sort_no asc, d.id asc
            """)
    List<MountedDetailRow> mountedDetails(
            @Param(BaseOperatingConstants.PARAM_PROJECT_ID) Long projectId,
            @Param(BaseOperatingConstants.PARAM_BASE_ID) Long baseId);

    /** 查询单条已挂载到目标基地的执行计价明细 */
    @Select("""
            select d.id as detailId, d.project_id as projectId,
                   p.code as projectCode, p.name as projectName,
                   pb.base_id as baseId, b.name as baseName,
                   coalesce(nullif(d.stage, ''), pl.stage) as stage,
                   d.data_type as dataType, d.unit, d.queue,
                   pb.ap_price as baseApPrice
              from prj_pricing_base pb
              join prj_pricing d on d.id = pb.execution_detail_id and d.deleted = false
              join prj_project p on p.id = d.project_id and p.deleted = false
              join base_info b on b.id = pb.base_id and b.deleted = false
              left join prj_pricing_line pl on pl.id = d.parent_line_id and pl.deleted = false
             where pb.deleted = false
               and pb.project_id = #{projectId}
               and pb.base_id = #{baseId}
               and pb.execution_detail_id = #{detailId}
               and d.supplier_id is null
               and coalesce(d.disabled, false) = false
            """)
    MountedDetailRow findMountedDetail(
            @Param(BaseOperatingConstants.PARAM_PROJECT_ID) long projectId,
            @Param(BaseOperatingConstants.PARAM_BASE_ID) long baseId,
            @Param(BaseOperatingConstants.PARAM_DETAIL_ID) long detailId);

    /** 查询指定期间全部基地经营任务日报原始量（包含计绩效与不计绩效任务） */
    @Select("""
            select t.id as taskId, t.project_id as projectId, t.base_id as baseId,
                   t.pricing_detail_id as pricingDetailId, d.report_date as reportDate, d.qty
              from base_task t
              join base_task_daily d on d.task_id = t.id and d.deleted = false
             where t.deleted = false
               and t.task_type = 'OPERATING'
               and t.pricing_detail_id is not null
               and (cast(#{projectId} as bigint) is null or t.project_id = #{projectId})
               and (cast(#{baseId} as bigint) is null or t.base_id = #{baseId})
               and d.report_date >= #{fromDate}
               and d.report_date <= #{toDate}
            """)
    List<OperatingDailyQtyRow> operatingTaskDailyQtys(
            @Param(BaseOperatingConstants.PARAM_PROJECT_ID) Long projectId,
            @Param(BaseOperatingConstants.PARAM_BASE_ID) Long baseId,
            @Param(BaseOperatingConstants.PARAM_FROM) LocalDate fromDate,
            @Param(BaseOperatingConstants.PARAM_TO) LocalDate toDate);

    /** 查询关联执行计价明细的基地经营任务列表（无聚合） */
    @Select("""
            select t.id, t.project_id as projectId, t.base_id as baseId,
                   t.pricing_detail_id as pricingDetailId
              from base_task t
             where t.deleted = false
               and t.task_type = 'OPERATING'
               and t.pricing_detail_id is not null
               and (cast(#{projectId} as bigint) is null or t.project_id = #{projectId})
               and (cast(#{baseId} as bigint) is null or t.base_id = #{baseId})
            """)
    List<OperatingTaskKeyRow> operatingTaskRows(
            @Param(BaseOperatingConstants.PARAM_PROJECT_ID) Long projectId,
            @Param(BaseOperatingConstants.PARAM_BASE_ID) Long baseId);
}
