package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.pricinghistory.entity.PricingHistoryEntity;
import com.jc.oa.pricinghistory.mapper.PricingHistoryRefMapper;
import com.jc.oa.pricinghistory.mapping.PricingHistoryMapping;
import com.jc.oa.pricinghistory.service.PricingHistoryContextSupport.Context;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地执行参考价历史计价沉淀 (ticket 03): 首次报价记录快照 (免原因);
 * 已有报价变动/清空/取消挂载/改单位清空追加前后报价、时间、操作人与原因.
 */
@Component
@RequiredArgsConstructor
public class PricingHistoryBaseWriteSupport {

    private final PricingHistoryContextSupport contextSupport;
    private final PricingHistoryRefMapper refMapper;
    private final PricingHistoryAppendSupport appendSupport;

    public void record(PricingHistoryInput.Base input) {
        Context ctx = contextSupport.ofProject(input.projectId());
        Map<String, PricingHistoryInput.BaseLine> before = byKey(input.beforeLines());
        Map<String, PricingHistoryInput.BaseLine> after = byKey(input.afterLines());
        for (PricingHistoryInput.BaseLine line : safe(input.afterLines())) {
            recordLine(input, ctx, before.get(keyOf(line)), line);
        }
        for (Map.Entry<String, PricingHistoryInput.BaseLine> entry : before.entrySet()) {
            if (!after.containsKey(entry.getKey()) && entry.getValue().apPrice() != null) {
                PricingHistoryInput.BaseLine old = entry.getValue();
                appendSupport.append(priceChange(input, ctx, old, old.apPrice(), null,
                        PricingHistoryConstants.REASON_BASE_UNMOUNT));
            }
        }
    }

    private void recordLine(PricingHistoryInput.Base input, Context ctx,
            PricingHistoryInput.BaseLine old, PricingHistoryInput.BaseLine line) {
        boolean changed = old == null
                || !PricingHistoryEntitySupport.sameDecimal(old.apPrice(), line.apPrice())
                || !OaTexts.text(old.dataType()).equals(OaTexts.text(line.dataType()))
                || !OaTexts.text(old.unit()).equals(OaTexts.text(line.unit()));
        if (!changed) {
            return;
        }
        appendSupport.append(snapshot(input, ctx, line));
        if (old != null && old.apPrice() != null
                && !PricingHistoryEntitySupport.sameDecimal(old.apPrice(), line.apPrice())) {
            appendSupport.append(priceChange(input, ctx, line, old.apPrice(), line.apPrice(),
                    PricingHistoryConstants.REASON_BASE_PRICING));
        }
    }

    private PricingHistoryEntity snapshot(PricingHistoryInput.Base input, Context ctx,
            PricingHistoryInput.BaseLine line) {
        String name = baseNameOf(line);
        String lineRef = PricingHistoryConstants.LINE_REF_BASE_REF + line.baseId()
                + ":" + line.executionDetailId();
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_BASE_REFERENCE, String.valueOf(line.baseId()),
                String.valueOf(line.executionDetailId()),
                PricingHistoryEntitySupport.priceDedupPart(line.apPrice()), PricingHistoryMapping.stamp());
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_BASE_REFERENCE, PricingHistoryConstants.DOC_PROJECT_PRICING,
                input.projectId(), ctx.projectCode(), lineRef, 1, dedup);
        contextSupport.apply(e, ctx);
        applyBaseFields(e, name, line);
        e.setBizDate(input.effectiveFrom() != null ? input.effectiveFrom() : OaTime.today());
        e.setExecRefPrice(line.apPrice());
        e.setEffectiveAt(OaTime.now());
        e.setChangeReason(PricingHistoryEntitySupport.reasonOr(input.reason(),
                PricingHistoryConstants.REASON_BASE_MOUNT));
        e.setPriceBasis(line.apPrice() == null ? PricingHistoryConstants.BASIS_UNKNOWN
                : PricingHistoryConstants.BASIS_BASE_REF);
        e.setMissing(PricingHistoryEntitySupport.missingJson(missingOf(ctx, line)));
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("baseId", line.baseId());
        snap.put("baseName", name);
        snap.put("apPrice", line.apPrice());
        e.setSnapshot(PricingHistoryEntitySupport.json(snap));
        return e;
    }

    private PricingHistoryEntity priceChange(PricingHistoryInput.Base input, Context ctx,
            PricingHistoryInput.BaseLine line, BigDecimal before, BigDecimal after, String fallbackReason) {
        String name = baseNameOf(line);
        String lineRef = PricingHistoryConstants.LINE_REF_BASE_REF + line.baseId()
                + ":" + line.executionDetailId();
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_PRICE_CHANGE, PricingHistoryConstants.PRICE_FIELD_EXEC_REF,
                "base", String.valueOf(line.baseId()), String.valueOf(line.executionDetailId()),
                PricingHistoryEntitySupport.priceDedupPart(before),
                PricingHistoryEntitySupport.priceDedupPart(after), PricingHistoryMapping.stamp());
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_PRICE_CHANGE, PricingHistoryConstants.DOC_PROJECT_PRICING,
                input.projectId(), ctx.projectCode(), lineRef, 1, dedup);
        contextSupport.apply(e, ctx);
        applyBaseFields(e, name, line);
        e.setBizDate(input.effectiveFrom() != null ? input.effectiveFrom() : OaTime.today());
        e.setPriceField(PricingHistoryConstants.PRICE_FIELD_EXEC_REF);
        e.setPriceBefore(before);
        e.setPriceAfter(after);
        e.setEffectiveAt(input.effectiveFrom() != null
                ? PricingHistoryEntitySupport.effectiveAt(input.effectiveFrom()) : OaTime.now());
        e.setOperatorName(PricingHistoryEntitySupport.operator());
        e.setChangeReason(PricingHistoryEntitySupport.reasonOr(input.reason(), fallbackReason));
        e.setMissing(PricingHistoryEntitySupport.missingJson(List.of()));
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("baseId", line.baseId());
        snap.put("baseName", name);
        snap.put("before", before);
        snap.put("after", after);
        e.setSnapshot(PricingHistoryEntitySupport.json(snap));
        return e;
    }

    private void applyBaseFields(PricingHistoryEntity e, String baseName, PricingHistoryInput.BaseLine line) {
        e.setCounterpartyId(line.baseId());
        e.setCounterpartyName(baseName);
        e.setBaseId(line.baseId());
        e.setBaseName(baseName);
        e.setExecutionDetailId(line.executionDetailId());
        e.setCustomerPricingId(line.customerPricingId());
        e.setStage(OaTexts.text(line.stage()));
        e.setDataType(OaTexts.text(line.dataType()));
        e.setUnit(OaTexts.text(line.unit()));
        e.setQueue(OaTexts.text(line.queue()));
        e.setRawNote(OaTexts.text(line.remark()));
    }

    private String baseNameOf(PricingHistoryInput.BaseLine line) {
        if (OaTexts.hasText(line.baseName())) {
            return OaTexts.trim(line.baseName());
        }
        PricingHistoryRefMapper.BaseRef ref = line.baseId() == null ? null : refMapper.base(line.baseId());
        return ref == null ? "" : OaTexts.text(ref.name());
    }

    private List<String> missingOf(Context ctx, PricingHistoryInput.BaseLine line) {
        List<String> missing = new ArrayList<>();
        contextSupport.addMissing(missing, ctx);
        if (line.customerPricingId() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_CUSTOMER_PRICING);
        }
        if (line.apPrice() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_EXEC_REF_PRICE);
        }
        return missing;
    }

    private static Map<String, PricingHistoryInput.BaseLine> byKey(List<PricingHistoryInput.BaseLine> lines) {
        Map<String, PricingHistoryInput.BaseLine> out = new LinkedHashMap<>();
        for (PricingHistoryInput.BaseLine line : safe(lines)) {
            out.put(keyOf(line), line);
        }
        return out;
    }

    private static String keyOf(PricingHistoryInput.BaseLine line) {
        return line.baseId() + ":" + line.executionDetailId();
    }

    private static <T> List<T> safe(List<T> list) {
        return list == null ? List.of() : list;
    }
}
