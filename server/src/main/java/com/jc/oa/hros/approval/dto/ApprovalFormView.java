package com.jc.oa.hros.approval.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 审批单据行视图 (列表/详情/写端点回显共用; V145 扩抄送/时长/路由留痕/扩展字段)。
 * ccUserIds 出数值列表 (JSONB 快照在 Mapping 单点展开); ext 出 JSON 原文 (前端按类型解析);
 * attachments 出 JSON 原文 (本刀, 前端解析下载); durationHours 一位小数小时 (补卡/调班 null);
 * currentSeq 当前节点序 (终态 null); resubmitFromId 重提来源单 (V162, 正常发起 null)。
 * startTime/endTime (工资考勤全链刀② C1): 加班/公出 (及事假小时制) 单据 ext.startTime/endTime HH:mm
 * 原样带出 (其余类型 null)。
 */
public record ApprovalFormView(
        Long id,
        Integer formType,
        String formTypeText,
        Integer status,
        String statusText,
        Long applicantUserId,
        String applicantName,
        String reason,
        String startDate,
        String endDate,
        Integer leaveType,
        Integer startSlot,
        Integer endSlot,
        String undoReason,
        String createdAt,
        List<Long> ccUserIds,
        String ext,
        String attachments,
        BigDecimal amount,
        BigDecimal durationHours,
        Long routeId,
        Long resubmitFromId,
        Integer currentSeq,
        String startTime,
        String endTime) {
}
