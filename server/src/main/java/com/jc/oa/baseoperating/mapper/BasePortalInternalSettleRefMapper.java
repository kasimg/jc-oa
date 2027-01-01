package com.jc.oa.baseoperating.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地门户内部结算参考完成量只读反查 Mapper（无 SQL 聚合，强制 zone=2 与 base_id 隔离）。
 * 仅读取经统一审批台审批通过并已入账（posted_at IS NOT NULL）的产量记录，严禁带入未审或驳回数据。
 */
@Mapper
public interface BasePortalInternalSettleRefMapper {

    /** 审批通过的每日产量明细投影行 */
    record ApprovedYieldEntryRow(
            long id,
            long baseId,
            long userId,
            long projectId,
            Long pricingDetailId,
            LocalDate entryDate,
            BigDecimal yieldQty) {
    }

    @Select("""
            SELECT e.id,
                   e.base_id           AS baseId,
                   e.user_id           AS userId,
                   t.project_id        AS projectId,
                   t.pricing_detail_id AS pricingDetailId,
                   e.entry_date        AS entryDate,
                   e.yield_qty         AS yieldQty
              FROM base_portal_daily_entry e
              JOIN base_task t ON t.id = e.task_id AND t.deleted = FALSE
             WHERE e.deleted = FALSE
               AND e.zone = 2
               AND e.base_id = #{baseId}
               AND e.task_id > 0
               AND e.approval_status = 'approved'
               AND e.posted_at IS NOT NULL
               AND t.pricing_detail_id IS NOT NULL
               AND (cast(#{projectId} as bigint) IS NULL OR t.project_id = #{projectId})
               AND e.entry_date >= #{fromDate}
               AND e.entry_date <= #{toDate}
            """)
    List<ApprovedYieldEntryRow> listApprovedYieldEntries(
            @Param("baseId") Long baseId,
            @Param("projectId") Long projectId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);
}
