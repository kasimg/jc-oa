package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.pricinghistory.entity.PricingHistoryEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 历史计价台账实体构造小件 (本域包内共享): 统一来源单据/判重键/操作人/JSONB 序列化口径.
 */
final class PricingHistoryEntitySupport {

    private PricingHistoryEntitySupport() {
    }

    static PricingHistoryEntity base(String side, String entryKind, String docKind, Long docId,
            String docCode, String lineRef, int version, String dedupKey) {
        PricingHistoryEntity e = new PricingHistoryEntity();
        e.setSide(side);
        e.setEntryKind(entryKind);
        e.setConditions("[]");
        e.setCalcBasis("{}");
        e.setSnapshot("{}");
        e.setMissing("[]");
        e.setSourceDocKind(OaTexts.text(docKind));
        e.setSourceDocId(docId);
        e.setSourceDocCode(OaTexts.text(docCode));
        e.setSourceLineRef(OaTexts.text(lineRef));
        e.setSourceVersion(version);
        e.setDedupKey(OaTexts.trim(dedupKey));
        e.setOperatorName(ActorUtils.nicknameOrSystem());
        e.setManualOverride(Boolean.FALSE);
        return e;
    }

    static String operator() {
        return ActorUtils.nicknameOrSystem();
    }

    static String json(Object value) {
        return OaJsonb.write(value);
    }

    static String missingJson(List<String> missing) {
        return OaJsonb.write(missing == null ? List.of() : missing);
    }

    static String reasonOr(String reason, String fallback) {
        return OaTexts.hasText(reason) ? OaTexts.trim(reason) : fallback;
    }

    static LocalDateTime effectiveAt(LocalDate date) {
        return date == null ? null : date.atStartOfDay();
    }

    static boolean sameDecimal(java.math.BigDecimal left, java.math.BigDecimal right) {
        if (left == null || right == null) {
            return left == right;
        }
        return left.compareTo(right) == 0;
    }

    static String priceDedupPart(java.math.BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    static Map<String, Object> customerSnapshotMap(PricingHistoryInput.CustomerLine line,
            PricingHistoryInput.CustomerLine old) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", line.id());
        map.put("customerStageId", line.customerStageId());
        map.put("dataType", OaTexts.text(line.dataType()));
        map.put("unit", OaTexts.text(line.unit()));
        map.put("queue", OaTexts.text(line.queue()));
        map.put("remark", OaTexts.text(line.remark()));
        map.put("arPrice", line.arPrice());
        map.put("estQty", line.estQty());
        map.put("supplierHeadcount", line.supplierHeadcount());
        boolean disabled = Boolean.TRUE.equals(line.disabled());
        map.put("disabled", disabled);
        map.put("available", !disabled);
        if (old != null) {
            boolean oldDisabled = Boolean.TRUE.equals(old.disabled());
            map.put("previousDisabled", oldDisabled);
            map.put("previousAvailable", !oldDisabled);
            putPreviousQueueAndRemark(map, old.queue(), old.remark());
        }
        return map;
    }

    private static void putPreviousQueueAndRemark(Map<String, Object> map, String queue, String remark) {
        map.put("previousQueue", OaTexts.text(queue));
        map.put("previousRemark", OaTexts.text(remark));
    }

    static Map<String, Object> execSnapshotMap(PricingHistoryInput.ExecDetail detail,
            PricingHistoryInput.ExecDetail old) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", detail.id());
        map.put("customerPricingId", detail.customerPricingId());
        map.put("stage", OaTexts.text(detail.stage()));
        map.put("dataType", OaTexts.text(detail.dataType()));
        map.put("unit", OaTexts.text(detail.unit()));
        map.put("queue", OaTexts.text(detail.queue()));
        map.put("remark", OaTexts.text(detail.remark()));
        map.put("apPrice", detail.apPrice());
        map.put("doneQty", detail.doneQty());
        map.put("doneManual", detail.doneManual());
        map.put("baseDone", detail.baseDone());
        boolean disabled = Boolean.TRUE.equals(detail.disabled());
        boolean available = !Boolean.FALSE.equals(detail.available());
        map.put("disabled", disabled);
        map.put("available", available);
        if (old != null) {
            map.put("previousDisabled", Boolean.TRUE.equals(old.disabled()));
            map.put("previousAvailable", !Boolean.FALSE.equals(old.available()));
            putPreviousQueueAndRemark(map, old.queue(), old.remark());
        }
        return map;
    }

    static final String SEP = "|";
}
