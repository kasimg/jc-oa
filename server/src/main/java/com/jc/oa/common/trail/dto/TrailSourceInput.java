package com.jc.oa.common.trail.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 原始凭证及识别结果留痕入参: 业务发生日期 occurredOn 与操作时间 (落库 created_at) 分开保存。
 */
public record TrailSourceInput(TrailDocumentInput doc, LocalDate occurredOn, String action,
        TrailActorInput actor, String reason, List<TrailAttachmentInput> attachments,
        Object ocrRaw, Object confirmed) {
}
