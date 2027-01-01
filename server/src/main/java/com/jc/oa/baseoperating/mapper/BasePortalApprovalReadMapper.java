package com.jc.oa.baseoperating.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 统一审批台只读联表查询 Mapper（强制 zone=2 且按 base_id 硬隔离）。
 */
@Mapper
public interface BasePortalApprovalReadMapper {

    /** 产量审批联表行 */
    record YieldApprovalRow(long id, long baseId, long userId, String userName,
            long projectId, String projectCode, String projectName, String projectStatus,
            Long pricingDetailId, String pricingDetailLabel, String unit,
            long taskId, String taskTitle, Long ownerUserId, String ownerName,
            LocalDate entryDate, BigDecimal hours, BigDecimal yieldQty,
            String approvalStatus, String rejectReason, LocalDateTime postedAt) {
    }

    /** 任务审批联表行 */
    record TaskApprovalRow(long id, long baseId, long claimerUserId, String userName,
            long projectId, String projectCode, String projectName, String projectStatus,
            Long pricingDetailId, String pricingDetailLabel, String unit,
            long taskId, String taskTitle, Long ownerUserId, String ownerName,
            LocalDate claimDate, String claimStatus, String rejectReason) {
    }

    @Select("""
            SELECT e.id,
                   e.base_id,
                   e.user_id,
                   COALESCE(u.real_name, u.username, '') AS user_name,
                   t.project_id,
                   COALESCE(p.code, '')                  AS project_code,
                   COALESCE(p.name, '')                  AS project_name,
                   COALESCE(p.status, 'in_progress')     AS project_status,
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
                   COALESCE(e.reject_reason, '')         AS reject_reason,
                   e.posted_at
              FROM base_portal_daily_entry e
              JOIN base_task t ON t.id = e.task_id AND t.deleted = FALSE
              LEFT JOIN prj_project p ON p.id = t.project_id AND p.deleted = FALSE
              LEFT JOIN prj_pricing_detail pd ON pd.id = t.pricing_detail_id AND pd.deleted = FALSE
              LEFT JOIN sys_user u ON u.id = e.user_id AND u.deleted = FALSE
             WHERE e.deleted = FALSE
               AND e.zone = 2
               AND e.base_id = #{baseId}
               AND e.task_id > 0
               AND e.approval_status IN ('pending', 'approved', 'rejected')
             ORDER BY e.entry_date DESC, e.id DESC
            """)
    List<YieldApprovalRow> listYieldByBaseId(@Param("baseId") Long baseId);

    @Select("""
            SELECT c.id,
                   c.base_id,
                   c.claimer_user_id,
                   COALESCE(u.real_name, u.username, '') AS user_name,
                   t.project_id,
                   COALESCE(p.code, '')                  AS project_code,
                   COALESCE(p.name, '')                  AS project_name,
                   COALESCE(p.status, 'in_progress')     AS project_status,
                   t.pricing_detail_id,
                   COALESCE(pd.label, '')                AS pricing_detail_label,
                   COALESCE(t.unit, '')                  AS unit,
                   c.task_id,
                   COALESCE(t.title, '')                 AS task_title,
                   t.owner_user_id,
                   COALESCE(t.owner_name, '')            AS owner_name,
                   c.claim_date,
                   c.claim_status,
                   COALESCE(c.reject_reason, '')         AS reject_reason
              FROM base_portal_task_claim c
              JOIN base_task t ON t.id = c.task_id AND t.deleted = FALSE
              LEFT JOIN prj_project p ON p.id = t.project_id AND p.deleted = FALSE
              LEFT JOIN prj_pricing_detail pd ON pd.id = t.pricing_detail_id AND pd.deleted = FALSE
              LEFT JOIN sys_user u ON u.id = c.claimer_user_id AND u.deleted = FALSE
             WHERE c.deleted = FALSE
               AND c.zone = 2
               AND c.base_id = #{baseId}
               AND c.active_flag = TRUE
             ORDER BY c.claim_date DESC, c.id DESC
            """)
    List<TaskApprovalRow> listTaskClaimsByBaseId(@Param("baseId") Long baseId);
}
