package com.jc.oa.common.trail.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.trail.TrailConstants;
import com.jc.oa.common.trail.TrailFieldRules;
import com.jc.oa.common.trail.dto.TrailActorInput;
import com.jc.oa.common.trail.dto.TrailAttachmentInput;
import com.jc.oa.common.trail.dto.TrailChangesInput;
import com.jc.oa.common.trail.dto.TrailDocumentInput;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.trail.dto.TrailSnapshotInput;
import com.jc.oa.common.trail.dto.TrailSourceInput;
import com.jc.oa.common.trail.dto.TrailStatusInput;
import com.jc.oa.common.trail.entity.BizTrailRecordEntity;
import com.jc.oa.common.trail.enums.TrailActionEnum;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.enums.TrailKindEnum;
import com.jc.oa.common.trail.enums.TrailVisibilityEnum;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 统一业务留痕实体造行 (factory 层): 四类记录 payload 结构与实体公共列单源构建。
 * 只造行不写库; 写库由 BizTrailWriteService 在同一业务事务内 insert。
 */
@Component
public class BizTrailFactory {

    public BizTrailRecordEntity source(TrailSourceInput in, TrailActorInput actor) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(TrailConstants.KEY_ATTACHMENTS, attachments(in.attachments()));
        payload.put(TrailConstants.KEY_OCR_RAW, in.ocrRaw());
        payload.put(TrailConstants.KEY_CONFIRMED, in.confirmed());
        payload.put(TrailConstants.KEY_DIFF, TrailFieldRules.diffOf(in.ocrRaw(), in.confirmed()));
        return base(TrailKindEnum.SOURCE_DOC, in.doc(), in.occurredOn(),
                actionOr(in.action(), TrailConstants.ACTION_SOURCE), actor, in.reason(), payload);
    }

    public BizTrailRecordEntity changes(TrailChangesInput in, TrailActorInput actor) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (TrailFieldChangeInput c : in.changes()) {
            items.add(changeMap(c));
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(TrailConstants.KEY_CHANGES, items);
        return base(TrailKindEnum.FIELD_CHANGE, in.doc(), in.occurredOn(),
                actionOr(in.action(), TrailConstants.ACTION_UPDATE), actor, in.reason(), payload);
    }

    public BizTrailRecordEntity status(TrailStatusInput in, TrailActorInput actor) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(TrailConstants.KEY_FROM_STATUS, OaTexts.trim(in.fromStatus()));
        payload.put(TrailConstants.KEY_TO_STATUS, OaTexts.trim(in.toStatus()));
        return base(TrailKindEnum.STATUS_CHANGE, in.doc(), in.occurredOn(),
                actionOr(in.action(), TrailConstants.ACTION_STATUS), actor, in.reason(), payload);
    }

    public BizTrailRecordEntity snapshot(TrailSnapshotInput in, TrailActorInput actor) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(TrailConstants.KEY_SNAPSHOT, snapshotMap(in.snapshot(), actor));
        return base(TrailKindEnum.CONFIRM_SNAPSHOT, in.doc(), in.occurredOn(),
                actionOr(in.action(), TrailConstants.ACTION_CONFIRM), actor, in.reason(), payload);
    }

    private Map<String, Object> snapshotMap(TrailSnapshotInput.Snapshot snap, TrailActorInput actor) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(TrailConstants.KEY_DOCUMENTS, snapshotDocs(snap.documents()));
        out.put(TrailConstants.KEY_RELATIONS, snap.relations());
        out.put(TrailConstants.KEY_BASIS, snap.basis());
        out.put(TrailConstants.KEY_RULE_VERSION, OaTexts.trim(snap.ruleVersion()));
        out.put(TrailConstants.KEY_AMOUNTS, snapshotAmounts(snap.amounts()));
        out.put(TrailConstants.KEY_DIFF, OaTexts.trim(snap.diff()));
        out.put(TrailConstants.KEY_CONCLUSION, OaTexts.trim(snap.conclusion()));
        out.put(TrailConstants.KEY_CONFIRMED_BY, OaTexts.firstNonBlank(snap.confirmedBy(), actor.actorName()));
        out.put(TrailConstants.KEY_CONFIRMED_AT,
                OaTexts.firstNonBlank(snap.confirmedAt(), OaTime.DATE_TIME.format(OaTime.now())));
        return out;
    }

    private List<Map<String, Object>> snapshotDocs(List<TrailSnapshotInput.DocRef> docs) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (docs == null) {
            return out;
        }
        for (TrailSnapshotInput.DocRef ref : docs) {
            Map<String, Object> item = new LinkedHashMap<>();
            String docType = canonicalDocType(ref.docType());
            item.put(TrailConstants.KEY_DOC_TYPE, docType);
            item.put(TrailConstants.KEY_DOC_ID, ref.docId() == null ? "" : String.valueOf(ref.docId()));
            item.put(TrailConstants.KEY_DOC_CODE, OaTexts.trim(ref.docCode()));
            item.put(TrailConstants.KEY_DOC_VERSION, ref.docVersion());
            out.add(item);
        }
        return out;
    }

    private List<Map<String, Object>> snapshotAmounts(List<TrailSnapshotInput.Amount> amounts) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (amounts == null) {
            return out;
        }
        for (TrailSnapshotInput.Amount amount : amounts) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put(TrailConstants.KEY_LABEL, OaTexts.trim(amount.label()));
            item.put(TrailConstants.KEY_FIELD, OaTexts.trim(amount.field()));
            item.put(TrailConstants.KEY_VALUE, amount.value());
            item.put(TrailConstants.KEY_SENSITIVITY,
                    TrailFieldRules.sensitivity(amount.field(), amount.label()).code());
            item.put(TrailConstants.KEY_MASKED, false);
            out.add(item);
        }
        return out;
    }

    private List<Map<String, Object>> attachments(List<TrailAttachmentInput> attachments) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (attachments == null) {
            return out;
        }
        for (TrailAttachmentInput a : attachments) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put(TrailConstants.KEY_ID, OaTexts.trim(a.id()));
            item.put(TrailConstants.KEY_NAME, OaTexts.trim(a.name()));
            item.put(TrailConstants.KEY_SIZE, a.size());
            item.put(TrailConstants.KEY_TYPE, OaTexts.trim(a.type()));
            item.put(TrailConstants.KEY_PATH, OaTexts.trim(a.path()));
            out.add(item);
        }
        return out;
    }

    private Map<String, Object> changeMap(TrailFieldChangeInput change) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put(TrailConstants.KEY_FIELD, OaTexts.trim(change.field()));
        item.put(TrailConstants.KEY_LABEL, OaTexts.trim(change.label()));
        item.put(TrailConstants.KEY_BEFORE, change.before());
        item.put(TrailConstants.KEY_AFTER, change.after());
        item.put(TrailConstants.KEY_SENSITIVITY,
                TrailFieldRules.sensitivity(change.field(), change.label()).code());
        item.put(TrailConstants.KEY_MASKED, false);
        return item;
    }

    private BizTrailRecordEntity base(TrailKindEnum kind, TrailDocumentInput doc, java.time.LocalDate occurredOn,
            String action, TrailActorInput actor, String reason, Map<String, Object> payload) {
        BizTrailRecordEntity row = new BizTrailRecordEntity();
        row.setKind(kind.code());
        row.setDocType(canonicalDocType(doc.docType()));
        row.setDocId(doc.docId());
        row.setDocCode(OaTexts.trim(doc.docCode()));
        row.setDocVersion(doc.docVersion());
        List<String> projectCodes = projectCodesOf(doc);
        row.setProjectCode(projectCodes.isEmpty() ? "" : projectCodes.get(0));
        row.setProjectName(OaTexts.trim(doc.projectName()));
        row.setProjectCodes(OaJsonb.write(projectCodes));
        row.setSupplierCode(OaTexts.trim(doc.supplierCode()));
        row.setSupplierName(OaTexts.trim(doc.supplierName()));
        row.setVisibility(visibilityOf(doc.visibility()));
        row.setOccurredOn(occurredOn);
        row.setAction(action);
        row.setSource(actor.source());
        row.setActorId(actor.actorId());
        row.setActorName(actor.actorName());
        row.setReason(OaTexts.trim(reason));
        row.setPayload(OaJsonb.write(payload));
        return row;
    }

    private static List<String> projectCodesOf(TrailDocumentInput doc) {
        Set<String> codes = new LinkedHashSet<>();
        if (doc.projectCodes() != null) {
            for (String code : doc.projectCodes()) {
                if (OaTexts.hasText(code)) {
                    codes.add(OaTexts.trim(code));
                }
            }
        }
        if (OaTexts.hasText(doc.projectCode())) {
            codes.add(OaTexts.trim(doc.projectCode()));
        }
        return new ArrayList<>(codes);
    }

    private static String canonicalDocType(String raw) {
        TrailDocTypeEnum type = TrailDocTypeEnum.of(raw);
        return type == null ? OaTexts.trim(raw) : type.code();
    }

    private static String visibilityOf(String raw) {
        TrailVisibilityEnum visibility = TrailVisibilityEnum.of(raw);
        return visibility == null ? TrailVisibilityEnum.INTERNAL.code() : visibility.code();
    }

    private static String actionOr(String raw, String fallback) {
        String code = TrailActionEnum.codeOf(raw);
        return OaTexts.hasText(code) ? code : fallback;
    }
}
