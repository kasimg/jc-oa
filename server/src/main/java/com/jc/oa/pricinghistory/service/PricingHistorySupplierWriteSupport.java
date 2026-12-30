package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.pricinghistory.entity.PricingHistoryEntity;
import com.jc.oa.pricinghistory.mapper.PricingHistoryRefMapper;
import com.jc.oa.pricinghistory.mapping.PricingHistoryMapping;
import com.jc.oa.pricinghistory.service.PricingHistoryContextSupport.Context;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.bizDateOf;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.byKey;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.effectiveAtOf;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.lineKey;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.parseDecimal;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.rangeMap;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.rangeOf;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.rangeRef;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.safe;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.sameRange;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.supplierNameOf;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.valueOf;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 供应商执行参考价 (时段区间/平铺改价) 历史计价沉淀: 新增/修改参考价保留适用期间与取价依据,
 * 已有区间改价/删价追加前后值、生效时间、操作人与原因, 不改写旧结算快照.
 */
@Component
@RequiredArgsConstructor
public class PricingHistorySupplierWriteSupport {

    private final PricingHistoryContextSupport contextSupport;
    private final PricingHistoryRefMapper refMapper;
    private final PricingHistoryAppendSupport appendSupport;
    private final PricingHistorySupplierRemoveSupport removeSupport;

    public void record(PricingHistoryInput.Supplier input) {
        Context ctx = contextSupport.ofProject(input.projectId());
        String supName = supplierNameOf(refMapper, input.supplierId());
        if (PricingHistoryConstants.EVENT_PARTY_REMOVE.equals(input.event())) {
            removeSupport.append(input, ctx, supName);
        }
        Map<String, PricingHistoryInput.SupplierLine> before = byKey(input.beforeLines());
        Map<String, PricingHistoryInput.SupplierLine> after = byKey(input.afterLines());
        for (PricingHistoryInput.SupplierLine line : safe(input.afterLines())) {
            PricingHistoryInput.SupplierLine old = before.get(lineKey(line));
            recordLine(input, ctx, supName, old, line);
        }
        for (Map.Entry<String, PricingHistoryInput.SupplierLine> e : before.entrySet()) {
            if (!after.containsKey(e.getKey())) {
                recordRemoved(input, ctx, supName, e.getValue());
            }
        }
    }

    private void recordRemoved(PricingHistoryInput.Supplier input, Context ctx, String supName,
            PricingHistoryInput.SupplierLine line) {
        List<PricingHistoryInput.SupplierRange> ranges = safe(line.ranges());
        if (ranges.isEmpty()) {
            if (line.apPrice() != null) {
                appendSupport.append(flatPriceChange(input, ctx, supName, line, line.apPrice(), null));
            }
            return;
        }
        for (PricingHistoryInput.SupplierRange range : ranges) {
            if (priced(range)) {
                appendSupport.append(rangePriceChange(input, ctx, supName, line, range, null));
            }
        }
    }

    private void recordLine(PricingHistoryInput.Supplier input, Context ctx, String supName,
            PricingHistoryInput.SupplierLine old, PricingHistoryInput.SupplierLine line) {
        List<PricingHistoryInput.SupplierRange> afterRanges = safe(line.ranges());
        List<PricingHistoryInput.SupplierRange> beforeRanges = old == null ? List.of() : safe(old.ranges());
        if (afterRanges.isEmpty()) {
            recordFlat(input, ctx, supName, old, line);
        } else {
            recordRanges(input, ctx, supName, beforeRanges, line, afterRanges);
        }
    }

    private void recordRanges(PricingHistoryInput.Supplier input, Context ctx, String supName,
            List<PricingHistoryInput.SupplierRange> beforeRanges, PricingHistoryInput.SupplierLine line,
            List<PricingHistoryInput.SupplierRange> afterRanges) {
        for (PricingHistoryInput.SupplierRange range : afterRanges) {
            PricingHistoryInput.SupplierRange oldRange = rangeOf(beforeRanges, range);
            if (oldRange != null && sameRange(oldRange, range)) {
                continue;
            }
            appendSupport.append(rangeSnapshot(input, ctx, supName, line, range));
            if (rangePriceChanged(oldRange, range)) {
                appendSupport.append(rangePriceChange(input, ctx, supName, line, oldRange, range));
            }
        }
        for (PricingHistoryInput.SupplierRange oldRange : beforeRanges) {
            if (rangeOf(afterRanges, oldRange) == null && priced(oldRange)) {
                appendSupport.append(rangePriceChange(input, ctx, supName, line, oldRange, null));
            }
        }
    }

    private void recordFlat(PricingHistoryInput.Supplier input, Context ctx, String supName,
            PricingHistoryInput.SupplierLine old, PricingHistoryInput.SupplierLine line) {
        boolean beforeEmpty = old == null || safe(old.ranges()).isEmpty();
        boolean changed = old == null || !beforeEmpty
                || !PricingHistoryEntitySupport.sameDecimal(old.apPrice(), line.apPrice())
                || !OaTexts.text(old.dataType()).equals(OaTexts.text(line.dataType()))
                || !OaTexts.text(old.unit()).equals(OaTexts.text(line.unit()));
        if (!changed) {
            return;
        }
        appendSupport.append(flatSnapshot(input, ctx, supName, line));
        if (old != null && !beforeEmpty) {
            for (PricingHistoryInput.SupplierRange oldRange : safe(old.ranges())) {
                if (priced(oldRange)) {
                    appendSupport.append(rangePriceChange(input, ctx, supName, old, oldRange, null));
                }
            }
        }
        if (old != null && old.apPrice() != null
                && !PricingHistoryEntitySupport.sameDecimal(old.apPrice(), line.apPrice())) {
            appendSupport.append(flatPriceChange(input, ctx, supName, line, old.apPrice(), line.apPrice()));
        }
    }

    private PricingHistoryEntity rangeSnapshot(PricingHistoryInput.Supplier input, Context ctx,
            String supName, PricingHistoryInput.SupplierLine line, PricingHistoryInput.SupplierRange range) {
        String lineRef = rangeRef(input.supplierId(), line, range);
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_SUPPLIER_REFERENCE, valueOf(input.supplierId()),
                valueOf(line.executionDetailId()), OaTexts.text(range.from()), OaTexts.text(range.to()),
                PricingHistoryEntitySupport.priceDedupPart(parseDecimal(range.ap())),
                PricingHistoryMapping.stamp());
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_SUPPLIER_REFERENCE, PricingHistoryConstants.DOC_PROJECT_PRICING,
                input.projectId(), ctx.projectCode(), lineRef, 1, dedup);
        contextSupport.apply(e, ctx);
        applyLine(e, input.supplierId(), supName, line);
        e.setBizDate(bizDateOf(range.from(), input.effectiveFrom()));
        e.setApplicableFrom(OaTime.parseDate(range.from()));
        e.setApplicableTo(OaTime.parseDate(range.to()));
        e.setExecRefPrice(parseDecimal(range.ap()));
        e.setChangeReason(OaTexts.trim(input.reason()));
        e.setPriceBasis(OaTexts.firstNonBlank(range.note(), PricingHistoryConstants.BASIS_SUPPLIER_RANGE));
        List<String> missing = missingOf(ctx, line);
        if (parseDecimal(range.ap()) == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_EXEC_REF_PRICE);
        }
        if (!OaTexts.hasText(range.from()) || !OaTexts.hasText(range.to())) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_APPLICABLE_PERIOD);
        }
        e.setMissing(PricingHistoryEntitySupport.missingJson(missing));
        e.setSnapshot(PricingHistoryEntitySupport.json(rangeMap(range)));
        return e;
    }

    private PricingHistoryEntity flatSnapshot(PricingHistoryInput.Supplier input, Context ctx,
            String supName, PricingHistoryInput.SupplierLine line) {
        String lineRef = PricingHistoryConstants.LINE_REF_SUPPLIER_RANGE + valueOf(input.supplierId())
                + ":" + valueOf(line.executionDetailId()) + ":flat";
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_SUPPLIER_REFERENCE, valueOf(input.supplierId()),
                valueOf(line.executionDetailId()), "flat",
                PricingHistoryEntitySupport.priceDedupPart(line.apPrice()), PricingHistoryMapping.stamp());
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_SUPPLIER_REFERENCE, PricingHistoryConstants.DOC_PROJECT_PRICING,
                input.projectId(), ctx.projectCode(), lineRef, 1, dedup);
        contextSupport.apply(e, ctx);
        applyLine(e, input.supplierId(), supName, line);
        e.setBizDate(input.effectiveFrom() != null ? input.effectiveFrom() : OaTime.today());
        e.setExecRefPrice(line.apPrice());
        e.setChangeReason(OaTexts.trim(input.reason()));
        e.setPriceBasis(line.apPrice() == null ? PricingHistoryConstants.BASIS_UNKNOWN
                : PricingHistoryConstants.BASIS_SUPPLIER_FLAT);
        List<String> missing = missingOf(ctx, line);
        if (line.apPrice() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_EXEC_REF_PRICE);
        }
        e.setMissing(PricingHistoryEntitySupport.missingJson(missing));
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("apPrice", line.apPrice());
        snap.put("flat", true);
        e.setSnapshot(PricingHistoryEntitySupport.json(snap));
        return e;
    }

    private PricingHistoryEntity rangePriceChange(PricingHistoryInput.Supplier input, Context ctx,
            String supName, PricingHistoryInput.SupplierLine line, PricingHistoryInput.SupplierRange oldRange,
            PricingHistoryInput.SupplierRange newRange) {
        String lineRef = rangeRef(input.supplierId(), line, oldRange);
        BigDecimal before = parseDecimal(oldRange.ap());
        BigDecimal after = newRange == null ? null : parseDecimal(newRange.ap());
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_PRICE_CHANGE, PricingHistoryConstants.PRICE_FIELD_EXEC_REF,
                valueOf(input.supplierId()), valueOf(line.executionDetailId()),
                OaTexts.text(oldRange.from()), OaTexts.text(oldRange.to()),
                PricingHistoryEntitySupport.priceDedupPart(before),
                PricingHistoryEntitySupport.priceDedupPart(after), PricingHistoryMapping.stamp());
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_PRICE_CHANGE, PricingHistoryConstants.DOC_PROJECT_PRICING,
                input.projectId(), ctx.projectCode(), lineRef, 1, dedup);
        contextSupport.apply(e, ctx);
        applyLine(e, input.supplierId(), supName, line);
        e.setApplicableFrom(OaTime.parseDate(oldRange.from()));
        e.setApplicableTo(OaTime.parseDate(oldRange.to()));
        e.setPriceField(PricingHistoryConstants.PRICE_FIELD_EXEC_REF);
        e.setPriceBefore(before);
        e.setPriceAfter(after);
        e.setEffectiveAt(effectiveAtOf(oldRange.from(), input.effectiveFrom()));
        e.setOperatorName(PricingHistoryEntitySupport.operator());
        e.setChangeReason(changeReasonOf(input, newRange));
        e.setMissing(PricingHistoryEntitySupport.missingJson(List.of()));
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("before", oldRange == null ? null : rangeMap(oldRange));
        snap.put("after", newRange == null ? null : rangeMap(newRange));
        e.setSnapshot(PricingHistoryEntitySupport.json(snap));
        return e;
    }

    private PricingHistoryEntity flatPriceChange(PricingHistoryInput.Supplier input, Context ctx,
            String supName, PricingHistoryInput.SupplierLine line, BigDecimal before, BigDecimal after) {
        String lineRef = PricingHistoryConstants.LINE_REF_SUPPLIER_RANGE + valueOf(input.supplierId())
                + ":" + valueOf(line.executionDetailId()) + ":flat";
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_PRICE_CHANGE, PricingHistoryConstants.PRICE_FIELD_EXEC_REF,
                valueOf(input.supplierId()), valueOf(line.executionDetailId()), "flat",
                PricingHistoryEntitySupport.priceDedupPart(before),
                PricingHistoryEntitySupport.priceDedupPart(after), PricingHistoryMapping.stamp());
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_PRICE_CHANGE, PricingHistoryConstants.DOC_PROJECT_PRICING,
                input.projectId(), ctx.projectCode(), lineRef, 1, dedup);
        contextSupport.apply(e, ctx);
        applyLine(e, input.supplierId(), supName, line);
        e.setPriceField(PricingHistoryConstants.PRICE_FIELD_EXEC_REF);
        e.setPriceBefore(before);
        e.setPriceAfter(after);
        e.setEffectiveAt(input.effectiveFrom() != null ? effectiveAtOf(null, input.effectiveFrom())
                : OaTime.now());
        e.setOperatorName(PricingHistoryEntitySupport.operator());
        e.setChangeReason(PricingHistoryEntitySupport.reasonOr(input.reason(),
                PricingHistoryConstants.REASON_SUPPLIER_PRICING));
        e.setMissing(PricingHistoryEntitySupport.missingJson(List.of()));
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("before", before);
        snap.put("after", after);
        e.setSnapshot(PricingHistoryEntitySupport.json(snap));
        return e;
    }

    private void applyLine(PricingHistoryEntity e, Long supplierId, String supName,
            PricingHistoryInput.SupplierLine line) {
        e.setCounterpartyId(supplierId);
        e.setCounterpartyName(supName);
        e.setSupplierId(supplierId);
        e.setSupplierName(supName);
        e.setExecutionDetailId(line.executionDetailId());
        e.setCustomerPricingId(line.customerPricingId());
        e.setStage(OaTexts.text(line.stage()));
        e.setDataType(OaTexts.text(line.dataType()));
        e.setUnit(OaTexts.text(line.unit()));
        e.setQueue(OaTexts.text(line.queue()));
        e.setRawNote(OaTexts.text(line.remark()));
    }

    private List<String> missingOf(Context ctx, PricingHistoryInput.SupplierLine line) {
        List<String> missing = new ArrayList<>();
        contextSupport.addMissing(missing, ctx);
        if (line.customerPricingId() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_CUSTOMER_PRICING);
        }
        return missing;
    }

    private String changeReasonOf(PricingHistoryInput.Supplier input,
            PricingHistoryInput.SupplierRange newRange) {
        return PricingHistoryEntitySupport.reasonOr(input.reason(),
                newRange == null ? PricingHistoryConstants.REASON_RANGE_DEL : PricingHistoryConstants.REASON_RANGE_EDIT);
    }

    private static boolean priced(PricingHistoryInput.SupplierRange range) {
        return parseDecimal(range.ap()) != null;
    }

    private static boolean rangePriceChanged(PricingHistoryInput.SupplierRange oldRange,
            PricingHistoryInput.SupplierRange range) {
        return oldRange != null && priced(oldRange)
                && !PricingHistoryEntitySupport.sameDecimal(
                        parseDecimal(oldRange.ap()), parseDecimal(range.ap()));
    }
}
