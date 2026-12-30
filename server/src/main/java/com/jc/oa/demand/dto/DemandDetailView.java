package com.jc.oa.demand.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.demand.DemandConstants;
import java.math.BigDecimal;
import java.util.List;

/**
 * GET /api/demand/detail 单行 (列表行全列 + 处理/验收/评分面 + 流水 logs + 留言 comments)。
 *
 * <p>Web 详情时间线直接吃 logs (按 id 正序) 与 comments (同序); 附件是 JSONB 元数据快照
 * (本体 FileStore biz=demand); 评分四维 1~5 + 综合分 (强制完成/无评价单为空, 均分只统计
 * 已评价单)。逾期未验收与列表同一现算判据。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {DemandConstants.READ_KEY_DETAIL})
public record DemandDetailView(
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
        String handleNote,
        String acceptNote,
        String closeReason,
        Integer ratingSpeed,
        Integer ratingProfessional,
        Integer ratingCommunication,
        Integer ratingOverall,
        BigDecimal ratingAvg,
        Boolean proxy,
        Boolean overdueVerify,
        List<DemandAttachView> attachments,
        List<DemandLogView> logs,
        List<DemandCommentView> comments) {
}