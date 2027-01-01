package com.jc.oa.baseoperating.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地门户 05 号工单只读统计查询 Mapper（强制 zone=2 且按 base_id 硬隔离）。
 * 严禁查询或返回基本工资/实发工资列。
 */
@Mapper
public interface BasePortalReportReadMapper {

    /** 产量与绩效原始行（含对应基地×计价明细的绩效规则参数） */
    record YieldReportRawRow(long id, long baseId, long userId, String userName,
            long projectId, String projectCode, String projectName,
            Long pricingDetailId, String pricingDetailLabel, String unit,
            long taskId, String taskTitle, Long ownerUserId, String ownerName,
            LocalDate entryDate, BigDecimal hours, BigDecimal yieldQty,
            String approvalStatus, BigDecimal floorQty, BigDecimal basePerf, BigDecimal overUnitPrice) {
    }

    /** 员工已领取任务摘要行 */
    record ClaimedTaskRow(long taskId, String taskTitle, String projectCode, String projectName,
            String pricingDetailLabel, String ownerName, LocalDate claimDate, String projectStatus) {
    }

    @Select("""
            SELECT e.id,
                   e.base_id,
                   e.user_id,
                   COALESCE(u.real_name, u.username, '') AS user_name,
                   t.project_id,
                   COALESCE(p.code, '')                  AS project_code,
                   COALESCE(p.name, '')                  AS project_name,
                   t.pricing_detail_id,
                   COALESCE(pd.label, '')                AS pricing_detail_label,
                   COALESCE(t.unit, '')                  AS unit,
                   e.task_id,
                   COALESCE(t.title, '')                 AS task_title,
                   t.owner_user_id,
                   COALESCE(t.owner_name, '')            AS owner_name,
                   e.entry_date,
                   e.hours,
                   e.yield_qty,
                   e.approval_status,
                   COALESCE(r.floor_qty, 0)              AS floor_qty,
                   COALESCE(r.base_perf, 0)              AS base_perf,
                   COALESCE(r.over_unit_price, 0)        AS over_unit_price
              FROM base_portal_daily_entry e
              JOIN base_task t ON t.id = e.task_id AND t.deleted = FALSE
              LEFT JOIN prj_project p ON p.id = t.project_id AND p.deleted = FALSE
              LEFT JOIN prj_pricing_detail pd ON pd.id = t.pricing_detail_id AND pd.deleted = FALSE
              LEFT JOIN base_perf_rule r
                     ON r.base_id = e.base_id
                    AND r.pricing_detail_id = t.pricing_detail_id
                    AND r.deleted = FALSE
              LEFT JOIN sys_user u ON u.id = e.user_id AND u.deleted = FALSE
             WHERE e.deleted = FALSE
               AND e.zone = 2
               AND e.base_id = #{baseId}
               AND e.task_id > 0
               AND e.entry_date >= #{startDate}
               AND e.entry_date <= #{endDate}
               AND e.approval_status IN ('pending', 'approved', 'rejected')
             ORDER BY e.entry_date ASC, e.id ASC
            """)
    List<YieldReportRawRow> listByBaseAndRange(
            @Param("baseId") Long baseId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Select("""
            SELECT c.task_id,
                   COALESCE(t.title, '')             AS task_title,
                   COALESCE(p.code, '')              AS project_code,
                   COALESCE(p.name, '')              AS project_name,
                   COALESCE(pd.label, '')            AS pricing_detail_label,
                   COALESCE(t.owner_name, '')        AS owner_name,
                   c.claim_date,
                   COALESCE(p.status, 'in_progress') AS project_status
              FROM base_portal_task_claim c
              JOIN base_task t ON t.id = c.task_id AND t.deleted = FALSE
              LEFT JOIN prj_project p ON p.id = t.project_id AND p.deleted = FALSE
              LEFT JOIN prj_pricing_detail pd ON pd.id = t.pricing_detail_id AND pd.deleted = FALSE
             WHERE c.deleted = FALSE
               AND c.zone = 2
               AND c.base_id = #{baseId}
               AND c.claimer_user_id = #{userId}
               AND c.active_flag = TRUE
               AND c.claim_status = 'approved'
             ORDER BY c.claim_date DESC, c.id DESC
            """)
    List<ClaimedTaskRow> listClaimedTasksByUser(
            @Param("baseId") Long baseId,
            @Param("userId") Long userId);
}
