package com.jc.oa.common.trail.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 字段变更留痕入参: 变更金额/时间归属/项目归属时 reason 必填 (validator 拦截)。
 */
public record TrailChangesInput(TrailDocumentInput doc, LocalDate occurredOn, String action,
        TrailActorInput actor, String reason, List<TrailFieldChangeInput> changes) {
}
