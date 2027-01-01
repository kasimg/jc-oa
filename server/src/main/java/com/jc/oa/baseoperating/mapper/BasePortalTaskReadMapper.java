package com.jc.oa.baseoperating.mapper;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地门户任务列表只读查询 Mapper（红线 19b：禁写，全表过滤 deleted = false）。
 */
@Mapper
public interface BasePortalTaskReadMapper {

    /** 基地门户任务投影行（去班组化：以 ownerUserId/ownerName 为准，兼容回落 leader_emp_id/leader_name） */
    record PortalTaskRow(long id, long baseId, long projectId, String projectCode,
            String projectName, LocalDate projectStartDate, Integer projectStatus,
            Long pricingDetailId, String pricingDetailLabel, String unit, String title,
            Long ownerUserId, String ownerName, Long perfRuleId) {
    }

    @Select("""
            select t.id,
                   t.base_id as baseId,
                   t.project_id as projectId,
                   coalesce(p.code, '') as projectCode,
                   coalesce(p.name, '') as projectName,
                   p.created_at::date as projectStartDate,
                   p.status as projectStatus,
                   t.pricing_detail_id as pricingDetailId,
                   trim(concat_ws(' / ',
                       nullif(coalesce(d.stage, t.stage, ''), ''),
                       nullif(coalesce(d.data_type, t.data_type, ''), ''),
                       nullif(coalesce(d.unit, t.unit, ''), '')
                   )) as pricingDetailLabel,
                   coalesce(d.unit, t.unit, '') as unit,
                   coalesce(nullif(t.title, ''), concat(coalesce(p.name, ''), ' × ', coalesce(d.data_type, t.data_type, '任务'))) as title,
                   coalesce(t.owner_user_id, t.leader_emp_id) as ownerUserId,
                   coalesce(nullif(t.owner_name, ''), t.leader_name, '') as ownerName,
                   t.perf_rule_id as perfRuleId
              from base_task t
              join prj_project p on p.id = t.project_id and p.deleted = false
              left join prj_pricing d on d.id = t.pricing_detail_id and d.deleted = false
             where t.deleted = false
               and t.task_type = 'OPERATING'
               and t.base_id = #{baseId}
             order by t.id desc
            """)
    List<PortalTaskRow> listByBaseId(@Param("baseId") long baseId);

    @Select("""
            select t.id,
                   t.base_id as baseId,
                   t.project_id as projectId,
                   coalesce(p.code, '') as projectCode,
                   coalesce(p.name, '') as projectName,
                   p.created_at::date as projectStartDate,
                   p.status as projectStatus,
                   t.pricing_detail_id as pricingDetailId,
                   trim(concat_ws(' / ',
                       nullif(coalesce(d.stage, t.stage, ''), ''),
                       nullif(coalesce(d.data_type, t.data_type, ''), ''),
                       nullif(coalesce(d.unit, t.unit, ''), '')
                   )) as pricingDetailLabel,
                   coalesce(d.unit, t.unit, '') as unit,
                   coalesce(nullif(t.title, ''), concat(coalesce(p.name, ''), ' × ', coalesce(d.data_type, t.data_type, '任务'))) as title,
                   coalesce(t.owner_user_id, t.leader_emp_id) as ownerUserId,
                   coalesce(nullif(t.owner_name, ''), t.leader_name, '') as ownerName,
                   t.perf_rule_id as perfRuleId
              from base_task t
              join prj_project p on p.id = t.project_id and p.deleted = false
              left join prj_pricing d on d.id = t.pricing_detail_id and d.deleted = false
             where t.deleted = false
               and t.task_type = 'OPERATING'
               and t.base_id = #{baseId}
               and t.id = #{taskId}
            """)
    PortalTaskRow findByBaseAndId(@Param("baseId") long baseId, @Param("taskId") long taskId);
}
