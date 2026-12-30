package com.jc.oa.common.trail.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.trail.TrailConstants;
import com.jc.oa.common.trail.dto.TimelineRowView;
import com.jc.oa.common.trail.dto.TimelineRowView.AttachmentView;
import com.jc.oa.common.trail.dto.TimelineRowView.FieldDiffView;
import com.jc.oa.common.trail.dto.TimelineRowView.SnapshotAmountView;
import com.jc.oa.common.trail.dto.TimelineRowView.SnapshotDocView;
import com.jc.oa.common.trail.dto.TimelineRowView.SnapshotView;
import com.jc.oa.common.trail.dto.TimelineRowView.SourceView;
import com.jc.oa.common.trail.dto.TimelineRowView.StatusView;
import com.jc.oa.common.trail.entity.BizTrailRecordEntity;
import com.jc.oa.common.trail.enums.TrailActionEnum;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.enums.TrailKindEnum;
import com.jc.oa.common.trail.enums.TrailSourceEnum;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 留痕实体 + 已脱敏 payload → 时间线行 View 纯映射 (mapping 层 final static)。
 * 四类详情按 kind 分桶; 无该桶数据时对应字段为空表/null (前端按 kind 渲染)。
 */
public final class TrailMapping {

    private TrailMapping() {
    }

    public static TimelineRowView row(BizTrailRecordEntity e, Map<String, Object> payload,
            String reason, String actorName) {
        TrailKindEnum kind = TrailKindEnum.of(e.getKind());
        String kindCode = kind == null ? OaTexts.text(e.getKind()) : kind.code();
        String docType = OaTexts.text(e.getDocType());
        String source = OaTexts.text(e.getSource());
        TrailSourceEnum sourceEnum = TrailSourceEnum.of(source);
        Details detail = detailsOf(kindCode, payload);
        return new TimelineRowView(
                e.getId() == null ? "" : String.valueOf(e.getId()),
                kindCode, kind == null ? kindCode : kind.text(),
                OaTexts.text(e.getAction()), TrailActionEnum.textOf(e.getAction()),
                docType, TrailDocTypeEnum.textOf(docType),
                e.getDocId() == null ? "" : String.valueOf(e.getDocId()),
                OaTexts.text(e.getDocCode()), e.getDocVersion(),
                OaTexts.text(e.getProjectCode()), OaTexts.text(e.getProjectName()),
                projectCodesOf(e), OaTexts.text(e.getSupplierCode()), OaTexts.text(e.getSupplierName()),
                e.getOccurredOn() == null ? "" : e.getOccurredOn().toString(),
                e.getCreatedAt() == null ? "" : OaTime.DATE_TIME.format(e.getCreatedAt()),
                OaTexts.text(actorName), source, sourceEnum == null ? source : sourceEnum.text(),
                OaTexts.text(reason),
                detail.changes(), detail.status(), detail.source(), detail.snapshot());
    }

    /** 裁项目编号后的时间线行 (嵌套详情按角色可见项目收窄; 其余字段原样保留) */
    public static TimelineRowView withProjectCodes(TimelineRowView r, List<String> projectCodes) {
        return new TimelineRowView(r.id(), r.kind(), r.kindText(), r.action(), r.actionText(),
                r.docType(), r.docTypeText(), r.docId(), r.docCode(), r.docVersion(),
                r.projectCode(), r.projectName(), projectCodes, r.supplierCode(), r.supplierName(),
                r.occurredOn(), r.operatedAt(), r.actorName(), r.source(), r.sourceText(),
                r.reason(), r.changes(), r.status(), r.sourceDoc(), r.snapshot());
    }

    private record Details(List<FieldDiffView> changes, StatusView status,
            SourceView source, SnapshotView snapshot) {
    }

    private static Details detailsOf(String kindCode, Map<String, Object> payload) {
        return new Details(
                TrailKindEnum.FIELD_CHANGE.code().equals(kindCode) ? changesOf(payload) : List.of(),
                TrailKindEnum.STATUS_CHANGE.code().equals(kindCode) ? statusOf(payload) : null,
                TrailKindEnum.SOURCE_DOC.code().equals(kindCode) ? sourceOf(payload) : null,
                TrailKindEnum.CONFIRM_SNAPSHOT.code().equals(kindCode) ? snapshotOf(payload) : null);
    }

    private static List<String> projectCodesOf(BizTrailRecordEntity e) {
        List<String> codes = OaJsonb.readStrList(OaTexts.text(e.getProjectCodes()));
        if (codes.isEmpty() && OaTexts.hasText(e.getProjectCode())) {
            return List.of(e.getProjectCode());
        }
        return codes;
    }

    private static List<FieldDiffView> changesOf(Map<String, Object> payload) {
        List<FieldDiffView> out = new ArrayList<>();
        for (Object item : asList(payload.get(TrailConstants.KEY_CHANGES))) {
            Map<String, Object> m = asMap(item);
            out.add(new FieldDiffView(OaTexts.text(m.get(TrailConstants.KEY_FIELD)),
                    OaTexts.text(m.get(TrailConstants.KEY_LABEL)),
                    OaTexts.text(m.get(TrailConstants.KEY_SENSITIVITY)),
                    m.get(TrailConstants.KEY_BEFORE), m.get(TrailConstants.KEY_AFTER),
                    Boolean.TRUE.equals(m.get(TrailConstants.KEY_MASKED))));
        }
        return out;
    }

    private static StatusView statusOf(Map<String, Object> payload) {
        return new StatusView(OaTexts.text(payload.get(TrailConstants.KEY_FROM_STATUS)),
                OaTexts.text(payload.get(TrailConstants.KEY_TO_STATUS)));
    }

    /** 原始凭证及识别结果 payload 解析 (发票读侧对照原件/OCR 原值/确认值/差异复用) */
    public static SourceView sourcePayload(String payloadJson) {
        return sourceOf(OaJsonb.readMap(payloadJson));
    }

    private static SourceView sourceOf(Map<String, Object> payload) {
        List<AttachmentView> attachments = new ArrayList<>();
        for (Object item : asList(payload.get(TrailConstants.KEY_ATTACHMENTS))) {
            Map<String, Object> m = asMap(item);
            attachments.add(new AttachmentView(OaTexts.text(m.get(TrailConstants.KEY_ID)),
                    OaTexts.text(m.get(TrailConstants.KEY_NAME)), longOf(m.get(TrailConstants.KEY_SIZE)),
                    OaTexts.text(m.get(TrailConstants.KEY_TYPE)), OaTexts.text(m.get(TrailConstants.KEY_PATH))));
        }
        return new SourceView(attachments, payload.get(TrailConstants.KEY_OCR_RAW),
                payload.get(TrailConstants.KEY_CONFIRMED), payload.get(TrailConstants.KEY_DIFF));
    }

    private static SnapshotView snapshotOf(Map<String, Object> payload) {
        Map<String, Object> snap = asMapOrEmpty(payload.get(TrailConstants.KEY_SNAPSHOT));
        List<SnapshotDocView> docs = new ArrayList<>();
        for (Object item : asList(snap.get(TrailConstants.KEY_DOCUMENTS))) {
            Map<String, Object> m = asMap(item);
            String docType = OaTexts.text(m.get(TrailConstants.KEY_DOC_TYPE));
            docs.add(new SnapshotDocView(docType, TrailDocTypeEnum.textOf(docType),
                    OaTexts.text(m.get(TrailConstants.KEY_DOC_ID)), OaTexts.text(m.get(TrailConstants.KEY_DOC_CODE)),
                    intOf(m.get(TrailConstants.KEY_DOC_VERSION))));
        }
        List<SnapshotAmountView> amounts = new ArrayList<>();
        for (Object item : asList(snap.get(TrailConstants.KEY_AMOUNTS))) {
            Map<String, Object> m = asMap(item);
            amounts.add(new SnapshotAmountView(OaTexts.text(m.get(TrailConstants.KEY_LABEL)),
                    OaTexts.text(m.get(TrailConstants.KEY_FIELD)), m.get(TrailConstants.KEY_VALUE),
                    OaTexts.text(m.get(TrailConstants.KEY_SENSITIVITY)),
                    Boolean.TRUE.equals(m.get(TrailConstants.KEY_MASKED))));
        }
        return new SnapshotView(docs, snap.get(TrailConstants.KEY_RELATIONS),
                snap.get(TrailConstants.KEY_BASIS), OaTexts.text(snap.get(TrailConstants.KEY_RULE_VERSION)),
                amounts, OaTexts.text(snap.get(TrailConstants.KEY_DIFF)),
                OaTexts.text(snap.get(TrailConstants.KEY_CONCLUSION)),
                OaTexts.text(snap.get(TrailConstants.KEY_CONFIRMED_BY)),
                OaTexts.text(snap.get(TrailConstants.KEY_CONFIRMED_AT)));
    }

    private static Integer intOf(Object value) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        Long parsed = longOf(value);
        return parsed == null ? null : parsed.intValue();
    }

    private static Long longOf(Object value) {
        if (value instanceof Number n) {
            return n.longValue();
        }
        return value == null || String.valueOf(value).isBlank() ? null : OaTexts.longOr(String.valueOf(value), null);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> asList(Object value) {
        return value instanceof List<?> list ? (List<Object>) list : List.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    private static Map<String, Object> asMapOrEmpty(Object value) {
        return asMap(value);
    }
}
