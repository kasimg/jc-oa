package com.jc.oa.demand.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.demand.DemandConstants;

/**
 * GET /api/demand 列表行 (mine/assigned/all 三视图共用行形状)。
 *
 * <p>逾期未验收 {@link #overdueVerify} 是<b>查询现算</b>不是落库态: status=2 且
 * finished_at 超 {@code DemandConstants.VERIFY_OVERDUE_DAYS} 天为真, 状态不变不自动结单
 * (判据单源 {@code DemandMapping.overdueVerify})。文本态一律服务端译好 (statusText/
 * priorityText/workloadText), 前端不揣码表。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {DemandConstants.READ_KEY})
public record DemandView(
        Long id,
        String code,
        String title,
        String description,
        String category,
        Integer priority,
        String priorityText,
        String dueDate,
        Long submitterUserId,
        String submitterName,
        Long handlerUserId,
        String handlerName,
        Integer status,
        String statusText,
        String submittedAt,
        String acceptedAt,
        String finishedAt,
        String verifiedAt,
        String closedAt,
        Integer workload,
        String workloadText,
        Boolean proxy,
        Boolean overdueVerify) {
}