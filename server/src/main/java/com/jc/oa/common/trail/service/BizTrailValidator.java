package com.jc.oa.common.trail.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.trail.TrailConstants;
import com.jc.oa.common.trail.TrailErrorCode;
import com.jc.oa.common.trail.TrailFieldRules;
import com.jc.oa.common.trail.dto.TimelineQuery;
import com.jc.oa.common.trail.dto.TrailActorInput;
import com.jc.oa.common.trail.dto.TrailChangesInput;
import com.jc.oa.common.trail.dto.TrailDocumentInput;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.trail.dto.TrailSnapshotInput;
import com.jc.oa.common.trail.dto.TrailSourceInput;
import com.jc.oa.common.trail.dto.TrailStatusInput;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.enums.TrailKindEnum;
import com.jc.oa.common.trail.enums.TrailSensitivityEnum;
import com.jc.oa.common.trail.enums.TrailSourceEnum;
import com.jc.oa.common.trail.enums.TrailVisibilityEnum;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * 统一业务留痕校验器 (校验外置出 Service, 红线 I 节 24): 单据身份/操作来源/关键更正原因/查询条件。
 * 命中即抛域 ErrorCode; 调用方在写入前校验, 失败不落库且随调用方事务回滚。
 */
@Component
public class BizTrailValidator {

    /** 原始凭证入参校验 → 归一后的操作来源 */
    public TrailActorInput validateSource(TrailSourceInput input) {
        if (input == null) {
            throw TrailErrorCode.SOURCE_INVALID.of();
        }
        requireDocument(input.doc());
        return requireActor(input.actor());
    }

    /** 字段变更入参校验: 关键字段 (金额/时间归属/项目归属) 变化必须说明原因 */
    public TrailActorInput validateChanges(TrailChangesInput input) {
        if (input == null || input.changes() == null || input.changes().isEmpty()) {
            throw TrailErrorCode.CHANGES_EMPTY.of();
        }
        requireDocument(input.doc());
        TrailActorInput actor = requireActor(input.actor());
        String reason = OaTexts.trim(input.reason());
        for (TrailFieldChangeInput change : input.changes()) {
            requireChange(change, reason);
        }
        return actor;
    }

    /** 状态流转入参校验 → 归一后的操作来源 */
    public TrailActorInput validateStatus(TrailStatusInput input) {
        if (input == null || !OaTexts.hasText(input.fromStatus()) && !OaTexts.hasText(input.toStatus())) {
            throw TrailErrorCode.STATUS_INVALID.of();
        }
        requireDocument(input.doc());
        return requireActor(input.actor());
    }

    /** 对账确认快照入参校验 → 归一后的操作来源 */
    public TrailActorInput validateSnapshot(TrailSnapshotInput input) {
        if (input == null || input.snapshot() == null) {
            throw TrailErrorCode.SNAPSHOT_INVALID.of();
        }
        requireDocument(input.doc());
        return requireActor(input.actor());
    }

    /** 时间线查询条件校验: 日期范围格式/先后与事件/单据类型值域 */
    public void validateQuery(TimelineQuery query) {
        if (query == null) {
            return;
        }
        LocalDate from = parseDate(query.from());
        LocalDate to = parseDate(query.to());
        if (from != null && to != null && from.isAfter(to)) {
            throw TrailErrorCode.QUERY_INVALID.of();
        }
        requireEvent(query.event());
        requireDocType(query.docType());
    }

    private static void requireEvent(String event) {
        if (OaTexts.hasText(event) && TrailKindEnum.of(event) == null) {
            throw TrailErrorCode.QUERY_INVALID.of();
        }
    }

    private static void requireDocType(String docType) {
        if (OaTexts.hasText(docType) && TrailDocTypeEnum.of(docType) == null) {
            throw TrailErrorCode.QUERY_INVALID.of();
        }
    }

    private void requireDocument(TrailDocumentInput doc) {
        if (doc == null || TrailDocTypeEnum.of(doc.docType()) == null
                || (doc.docId() == null && !OaTexts.hasText(doc.docCode()))) {
            throw TrailErrorCode.DOC_INVALID.of();
        }
        if (OaTexts.hasText(doc.visibility()) && TrailVisibilityEnum.of(doc.visibility()) == null) {
            throw TrailErrorCode.DOC_INVALID.of();
        }
    }

    private TrailActorInput requireActor(TrailActorInput actor) {
        TrailActorInput raw = actor == null ? TrailActorInput.currentUser() : actor;
        TrailSourceEnum source = OaTexts.hasText(raw.source())
                ? TrailSourceEnum.of(raw.source()) : TrailSourceEnum.USER;
        if (source == null) {
            throw TrailErrorCode.ACTOR_INVALID.of();
        }
        String name = OaTexts.trim(raw.actorName());
        if (!OaTexts.hasText(name)) {
            name = source == TrailSourceEnum.SYSTEM ? TrailConstants.SYSTEM_ACTOR
                    : OaTexts.trim(com.jc.oa.common.security.ActorUtils.nicknameOrSystem());
        }
        return new TrailActorInput(source.code(), raw.actorId(), name);
    }

    private void requireChange(TrailFieldChangeInput change, String reason) {
        if (change == null || !OaTexts.hasText(change.field())) {
            throw TrailErrorCode.FIELD_INVALID.of();
        }
        TrailSensitivityEnum sensitivity = TrailFieldRules.sensitivity(change.field(), change.label());
        if (sensitivity.sensitive() && TrailFieldRules.changed(change.before(), change.after())
                && !OaTexts.hasText(reason)) {
            String name = OaTexts.hasText(change.label()) ? OaTexts.trim(change.label()) : OaTexts.trim(change.field());
            throw TrailErrorCode.REASON_REQUIRED.of(name);
        }
    }

    private static LocalDate parseDate(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        LocalDate parsed = OaTime.parseDate(raw);
        if (parsed == null) {
            throw TrailErrorCode.QUERY_INVALID.of();
        }
        return parsed;
    }
}
