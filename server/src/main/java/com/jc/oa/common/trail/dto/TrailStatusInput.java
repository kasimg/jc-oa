package com.jc.oa.common.trail.dto;

import java.time.LocalDate;

/**
 * 状态流转留痕入参: 前后状态 + 触发动作 + 操作来源 + 时间 + 原因。
 */
public record TrailStatusInput(TrailDocumentInput doc, LocalDate occurredOn, String action,
        TrailActorInput actor, String reason, String fromStatus, String toStatus) {
}
