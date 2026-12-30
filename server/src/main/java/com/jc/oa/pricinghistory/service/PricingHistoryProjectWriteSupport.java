package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.pricinghistory.entity.PricingHistoryEntity;
import com.jc.oa.pricinghistory.mapper.PricingHistoryRefMapper;
import com.jc.oa.pricinghistory.mapping.PricingHistoryMapping;
import com.jc.oa.pricinghistory.service.PricingHistoryContextSupport.Context;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 项目客户计价行 (承接单价/预估量) 与执行计价明细 (执行参考价/完成量) 的历史计价沉淀:
 * 仅新增或字段有变化时追加新快照 (重复保存幂等), 承接单价/执行参考价变动另追加调价留痕, 不改写旧账.
 */
@Component
@RequiredArgsConstructor
public class PricingHistoryProjectWriteSupport {

    private static final String EMPTY_MISSING = PricingHistoryEntitySupport.missingJson(List.of());

    private final PricingHistoryContextSupport contextSupport;
    private final PricingHistoryRefMapper refMapper;
    private final PricingHistoryAppendSupport appendSupport;

    public void record(PricingHistoryInput.Project input) {
        Context ctx = contextSupport.ofProject(input.projectId());
        recordCustomerLines(input, ctx);
        recordExecDetails(input, ctx);
    }

    private void recordCustomerLines(PricingHistoryInput.Project input, Context ctx) {
        Map<Long, PricingHistoryInput.CustomerLine> before = byCustomerId(input.beforeCustomerLines());
        for (PricingHistoryInput.CustomerLine line : safe(input.afterCustomerLines())) {
            PricingHistoryInput.CustomerLine old = before.get(line.id());
            if (old != null && sameCustomerLine(old, line)) {
                continue;
            }
            appendSupport.append(customerSnapshot(input, ctx, line, old));
            if (old != null && old.arPrice() != null
                    && !PricingHistoryEntitySupport.sameDecimal(old.arPrice(), line.arPrice())) {
                appendSupport.append(customerPriceChange(input, ctx, old, line));
            }
        }
    }

    private void recordExecDetails(PricingHistoryInput.Project input, Context ctx) {
        Map<Long, PricingHistoryInput.ExecDetail> before = byExecId(input.beforeExecDetails());
        for (PricingHistoryInput.ExecDetail detail : safe(input.afterExecDetails())) {
            PricingHistoryInput.ExecDetail old = before.get(detail.id());
            if (old != null && sameExecDetail(old, detail)) {
                continue;
            }
            appendSupport.append(execSnapshot(input, ctx, detail, old));
            if (old != null && old.apPrice() != null
                    && !PricingHistoryEntitySupport.sameDecimal(old.apPrice(), detail.apPrice())) {
                appendSupport.append(execPriceChange(input, ctx, old, detail));
            }
        }
    }

    private PricingHistoryEntity customerSnapshot(PricingHistoryInput.Project input, Context ctx,
            PricingHistoryInput.CustomerLine line, PricingHistoryInput.CustomerLine old) {
        String lineRef = PricingHistoryConstants.LINE_REF_CUSTOMER_PRICING + line.id();
        String stamp = PricingHistoryMapping.stamp();
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_CUSTOMER,
                PricingHistoryConstants.KIND_CUSTOMER_PRICING, PricingHistoryConstants.DOC_PROJECT_PRICING,
                String.valueOf(input.projectId()), lineRef, stamp);
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_CUSTOMER,
                PricingHistoryConstants.KIND_CUSTOMER_PRICING, PricingHistoryConstants.DOC_PROJECT_PRICING,
                input.projectId(), ctx.projectCode(), lineRef, 1, dedup);
        contextSupport.apply(e, ctx);
        e.setCounterpartyId(ctx.customerId());
        e.setCounterpartyName(ctx.customerName());
        e.setBizDate(OaTime.today());
        e.setStage(stageName(line.customerStageId()));
        e.setDataType(OaTexts.text(line.dataType()));
        e.setUnit(OaTexts.text(line.unit()));
        e.setQueue(OaTexts.text(line.queue()));
        e.setRawNote(OaTexts.text(line.remark()));
        e.setArPrice(line.arPrice());
        e.setEstQty(line.estQty());
        e.setCustomerPricingId(line.id());
        e.setPriceBasis(PricingHistoryConstants.BASIS_CUSTOMER_PRICING);
        e.setEffectiveAt(OaTime.now());
        e.setOperatorName(PricingHistoryEntitySupport.operator());
        e.setChangeReason(OaTexts.trim(input.reason()));
        e.setMissing(PricingHistoryEntitySupport.missingJson(customerMissing(ctx, line)));
        e.setSnapshot(PricingHistoryEntitySupport.json(
                PricingHistoryEntitySupport.customerSnapshotMap(line, old)));
        return e;
    }

    private PricingHistoryEntity customerPriceChange(PricingHistoryInput.Project input, Context ctx,
            PricingHistoryInput.CustomerLine old, PricingHistoryInput.CustomerLine line) {
        String lineRef = PricingHistoryConstants.LINE_REF_CUSTOMER_PRICING + line.id();
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_CUSTOMER,
                PricingHistoryConstants.KIND_PRICE_CHANGE, PricingHistoryConstants.PRICE_FIELD_AR, lineRef,
                PricingHistoryEntitySupport.priceDedupPart(old.arPrice()),
                PricingHistoryEntitySupport.priceDedupPart(line.arPrice()),
                PricingHistoryMapping.stamp());
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_CUSTOMER,
                PricingHistoryConstants.KIND_PRICE_CHANGE, PricingHistoryConstants.DOC_PROJECT_PRICING,
                input.projectId(), ctx.projectCode(), lineRef, 1, dedup);
        contextSupport.apply(e, ctx);
        e.setCounterpartyId(ctx.customerId());
        e.setCounterpartyName(ctx.customerName());
        e.setBizDate(OaTime.today());
        e.setStage(stageName(line.customerStageId()));
        e.setDataType(OaTexts.text(line.dataType()));
        e.setUnit(OaTexts.text(line.unit()));
        e.setQueue(OaTexts.text(line.queue()));
        e.setCustomerPricingId(line.id());
        e.setPriceField(PricingHistoryConstants.PRICE_FIELD_AR);
        e.setPriceBefore(old.arPrice());
        e.setPriceAfter(line.arPrice());
        e.setEffectiveAt(OaTime.now());
        e.setOperatorName(PricingHistoryEntitySupport.operator());
        e.setChangeReason(OaTexts.trim(input.reason()));
        e.setMissing(EMPTY_MISSING);
        e.setSnapshot(PricingHistoryEntitySupport.json(
                PricingHistoryEntitySupport.customerSnapshotMap(line, old)));
        return e;
    }

    private PricingHistoryEntity execSnapshot(PricingHistoryInput.Project input, Context ctx,
            PricingHistoryInput.ExecDetail detail, PricingHistoryInput.ExecDetail old) {
        String lineRef = PricingHistoryConstants.LINE_REF_EXECUTION_DETAIL + detail.id();
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_EXECUTION_DETAIL, PricingHistoryConstants.DOC_PROJECT_PRICING,
                String.valueOf(input.projectId()), lineRef, PricingHistoryMapping.stamp());
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_EXECUTION_DETAIL, PricingHistoryConstants.DOC_PROJECT_PRICING,
                input.projectId(), ctx.projectCode(), lineRef, 1, dedup);
        contextSupport.apply(e, ctx);
        applyExecFields(e, detail);
        e.setBizDate(OaTime.today());
        e.setExecRefPrice(detail.apPrice());
        e.setQty(detail.doneQty());
        e.setPriceBasis(detail.apPrice() == null ? PricingHistoryConstants.BASIS_UNKNOWN
                : PricingHistoryConstants.BASIS_PROJECT_REF);
        e.setExecutionDetailId(detail.id());
        e.setCustomerPricingId(detail.customerPricingId());
        e.setEffectiveAt(OaTime.now());
        e.setOperatorName(PricingHistoryEntitySupport.operator());
        e.setChangeReason(OaTexts.trim(input.reason()));
        e.setMissing(PricingHistoryEntitySupport.missingJson(execMissing(ctx, detail)));
        e.setSnapshot(PricingHistoryEntitySupport.json(
                PricingHistoryEntitySupport.execSnapshotMap(detail, old)));
        return e;
    }

    private PricingHistoryEntity execPriceChange(PricingHistoryInput.Project input, Context ctx,
            PricingHistoryInput.ExecDetail old, PricingHistoryInput.ExecDetail detail) {
        String lineRef = PricingHistoryConstants.LINE_REF_EXECUTION_DETAIL + detail.id();
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_PRICE_CHANGE, PricingHistoryConstants.PRICE_FIELD_EXEC_REF,
                lineRef, PricingHistoryEntitySupport.priceDedupPart(old.apPrice()),
                PricingHistoryEntitySupport.priceDedupPart(detail.apPrice()), PricingHistoryMapping.stamp());
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_PRICE_CHANGE, PricingHistoryConstants.DOC_PROJECT_PRICING,
                input.projectId(), ctx.projectCode(), lineRef, 1, dedup);
        contextSupport.apply(e, ctx);
        applyExecFields(e, detail);
        e.setBizDate(OaTime.today());
        e.setExecutionDetailId(detail.id());
        e.setCustomerPricingId(detail.customerPricingId());
        e.setPriceField(PricingHistoryConstants.PRICE_FIELD_EXEC_REF);
        e.setPriceBefore(old.apPrice());
        e.setPriceAfter(detail.apPrice());
        e.setEffectiveAt(OaTime.now());
        e.setOperatorName(PricingHistoryEntitySupport.operator());
        e.setChangeReason(OaTexts.trim(input.reason()));
        e.setMissing(EMPTY_MISSING);
        e.setSnapshot(PricingHistoryEntitySupport.json(
                PricingHistoryEntitySupport.execSnapshotMap(detail, old)));
        return e;
    }

    private static void applyExecFields(PricingHistoryEntity e, PricingHistoryInput.ExecDetail detail) {
        e.setStage(OaTexts.text(detail.stage()));
        e.setDataType(OaTexts.text(detail.dataType()));
        e.setUnit(OaTexts.text(detail.unit()));
        e.setQueue(OaTexts.text(detail.queue()));
        e.setRawNote(OaTexts.text(detail.remark()));
    }

    private String stageName(Long customerStageId) {
        if (customerStageId == null) {
            return "";
        }
        return OaTexts.text(refMapper.customerStageName(customerStageId));
    }

    private List<String> customerMissing(Context ctx, PricingHistoryInput.CustomerLine line) {
        List<String> missing = new ArrayList<>();
        contextSupport.addMissing(missing, ctx);
        if (line.arPrice() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_AR_PRICE);
        }
        return missing;
    }

    private List<String> execMissing(Context ctx, PricingHistoryInput.ExecDetail detail) {
        List<String> missing = new ArrayList<>();
        contextSupport.addMissing(missing, ctx);
        if (detail.customerPricingId() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_CUSTOMER_PRICING);
        }
        if (detail.apPrice() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_EXEC_REF_PRICE);
        }
        return missing;
    }

    private static Map<Long, PricingHistoryInput.CustomerLine> byCustomerId(
            List<PricingHistoryInput.CustomerLine> lines) {
        Map<Long, PricingHistoryInput.CustomerLine> out = new LinkedHashMap<>();
        for (PricingHistoryInput.CustomerLine line : safe(lines)) {
            if (line.id() != null) {
                out.put(line.id(), line);
            }
        }
        return out;
    }

    private static Map<Long, PricingHistoryInput.ExecDetail> byExecId(
            List<PricingHistoryInput.ExecDetail> lines) {
        Map<Long, PricingHistoryInput.ExecDetail> out = new LinkedHashMap<>();
        for (PricingHistoryInput.ExecDetail line : safe(lines)) {
            if (line.id() != null) {
                out.put(line.id(), line);
            }
        }
        return out;
    }

    private static boolean sameCustomerLine(PricingHistoryInput.CustomerLine a,
            PricingHistoryInput.CustomerLine b) {
        return java.util.Objects.equals(a.customerStageId(), b.customerStageId())
                && OaTexts.text(a.dataType()).equals(OaTexts.text(b.dataType()))
                && OaTexts.text(a.unit()).equals(OaTexts.text(b.unit()))
                && OaTexts.text(a.queue()).equals(OaTexts.text(b.queue()))
                && OaTexts.text(a.remark()).equals(OaTexts.text(b.remark()))
                && PricingHistoryEntitySupport.sameDecimal(a.arPrice(), b.arPrice())
                && PricingHistoryEntitySupport.sameDecimal(a.estQty(), b.estQty())
                && java.util.Objects.equals(a.supplierHeadcount(), b.supplierHeadcount())
                && Boolean.TRUE.equals(a.disabled()) == Boolean.TRUE.equals(b.disabled());
    }

    private static boolean sameExecDetail(PricingHistoryInput.ExecDetail a,
            PricingHistoryInput.ExecDetail b) {
        return java.util.Objects.equals(a.customerPricingId(), b.customerPricingId())
                && OaTexts.text(a.stage()).equals(OaTexts.text(b.stage()))
                && OaTexts.text(a.dataType()).equals(OaTexts.text(b.dataType()))
                && OaTexts.text(a.unit()).equals(OaTexts.text(b.unit()))
                && OaTexts.text(a.queue()).equals(OaTexts.text(b.queue()))
                && OaTexts.text(a.remark()).equals(OaTexts.text(b.remark()))
                && PricingHistoryEntitySupport.sameDecimal(a.apPrice(), b.apPrice())
                && PricingHistoryEntitySupport.sameDecimal(a.doneQty(), b.doneQty())
                && PricingHistoryEntitySupport.sameDecimal(a.doneManual(), b.doneManual())
                && PricingHistoryEntitySupport.sameDecimal(a.baseDone(), b.baseDone())
                && Boolean.TRUE.equals(a.disabled()) == Boolean.TRUE.equals(b.disabled())
                && !Boolean.FALSE.equals(a.available()) == !Boolean.FALSE.equals(b.available());
    }

    private static <T> List<T> safe(List<T> list) {
        return list == null ? List.of() : list;
    }
}
