package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.pricinghistory.entity.PricingHistoryEntity;
import com.jc.oa.pricinghistory.mapping.PricingHistoryMapping;
import com.jc.oa.pricinghistory.service.PricingHistoryContextSupport.Context;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 询报价记录历史计价沉淀 (ticket 06): 新建/编辑/未成交/关联项目均自动留档;
 * 编辑报价保留前后值与原因, 未立项时项目/归属显式标缺失, 不产生应收应付与调价不留痕.
 */
@Component
@RequiredArgsConstructor
public class PricingHistoryInquiryWriteSupport {

    private final PricingHistoryContextSupport contextSupport;
    private final PricingHistoryAppendSupport appendSupport;

    public void record(PricingHistoryInput.Inquiry input) {
        Context ctx = input.projectId() != null
                ? contextSupport.ofProject(input.projectId())
                : contextSupport.ofCustomer(input.customerId(), input.customerName());
        appendSupport.append(snapshotEntity(input, ctx));
        if (isPriceChanged(input.beforeQuotePrice(), input.quotePrice())) {
            appendSupport.append(priceChangeEntity(input, ctx));
        }
    }

    private static boolean isPriceChanged(java.math.BigDecimal before, java.math.BigDecimal after) {
        return before != null && !PricingHistoryEntitySupport.sameDecimal(before, after);
    }

    private PricingHistoryEntity snapshotEntity(PricingHistoryInput.Inquiry in, Context ctx) {
        String code = PricingHistoryConstants.INQUIRY_CODE_PREFIX + in.id();
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_CUSTOMER,
                PricingHistoryConstants.KIND_INQUIRY, PricingHistoryConstants.DOC_INQUIRY,
                String.valueOf(in.id()), PricingHistoryConstants.LINE_REF_INQUIRY, versionTag(in.version()));
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_CUSTOMER,
                PricingHistoryConstants.KIND_INQUIRY, PricingHistoryConstants.DOC_INQUIRY, in.id(), code,
                PricingHistoryConstants.LINE_REF_INQUIRY, versionOf(in.version()), dedup);
        contextSupport.apply(e, ctx);
        e.setCounterpartyId(in.customerId() != null ? in.customerId() : ctx.customerId());
        e.setCounterpartyName(OaTexts.firstNonBlank(in.customerName(), ctx.customerName()));
        e.setBizDate(in.bizDate());
        applyInquiryFields(e, in);
        e.setArPrice(in.quotePrice());
        e.setCustomerAmount(in.quoteAmount());
        e.setPriceBasis(OaTexts.firstNonBlank(in.source(), PricingHistoryConstants.BASIS_INQUIRY));
        e.setMissing(PricingHistoryEntitySupport.missingJson(missingOf(in, ctx)));
        e.setSnapshot(PricingHistoryEntitySupport.json(snapshotOf(in)));
        return e;
    }

    private PricingHistoryEntity priceChangeEntity(PricingHistoryInput.Inquiry in, Context ctx) {
        String code = PricingHistoryConstants.INQUIRY_CODE_PREFIX + in.id();
        String before = PricingHistoryEntitySupport.priceDedupPart(in.beforeQuotePrice());
        String after = PricingHistoryEntitySupport.priceDedupPart(in.quotePrice());
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_CUSTOMER,
                PricingHistoryConstants.KIND_PRICE_CHANGE, PricingHistoryConstants.DOC_INQUIRY,
                String.valueOf(in.id()), PricingHistoryConstants.PRICE_FIELD_AR, before, after,
                versionTag(in.version()));
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_CUSTOMER,
                PricingHistoryConstants.KIND_PRICE_CHANGE, PricingHistoryConstants.DOC_INQUIRY, in.id(), code,
                PricingHistoryConstants.LINE_REF_INQUIRY, versionOf(in.version()), dedup);
        contextSupport.apply(e, ctx);
        e.setCounterpartyId(in.customerId() != null ? in.customerId() : ctx.customerId());
        e.setCounterpartyName(OaTexts.firstNonBlank(in.customerName(), ctx.customerName()));
        e.setBizDate(in.bizDate());
        applyInquiryFields(e, in);
        e.setPriceField(PricingHistoryConstants.PRICE_FIELD_AR);
        e.setPriceBefore(in.beforeQuotePrice());
        e.setPriceAfter(in.quotePrice());
        e.setEffectiveAt(com.jc.oa.common.base.OaTime.now());
        e.setOperatorName(PricingHistoryEntitySupport.operator());
        e.setChangeReason(PricingHistoryEntitySupport.reasonOr(in.reason(),
                PricingHistoryConstants.REASON_INQUIRY_UPDATE));
        e.setMissing(PricingHistoryEntitySupport.missingJson(List.of()));
        e.setSnapshot(PricingHistoryEntitySupport.json(snapshotOf(in)));
        return e;
    }

    private static void applyInquiryFields(PricingHistoryEntity e, PricingHistoryInput.Inquiry in) {
        e.setStage(OaTexts.text(in.stage()));
        e.setDataType(OaTexts.text(in.dataType()));
        e.setUnit(OaTexts.text(in.unit()));
        e.setQueue(OaTexts.text(in.queue()));
        e.setConditions(OaTexts.hasText(in.conditionsJson()) ? in.conditionsJson() : "[]");
        e.setRawNote(OaTexts.text(in.rawNote()));
    }

    private List<String> missingOf(PricingHistoryInput.Inquiry in, Context ctx) {
        List<String> missing = new ArrayList<>();
        contextSupport.addMissing(missing, ctx);
        if (in.projectId() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_PROJECT);
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_OWNERSHIP);
        }
        if (in.quotePrice() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_AR_PRICE);
        }
        if (!OaTexts.hasText(in.source())) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_PRICE_SOURCE);
        }
        return missing;
    }

    private static Map<String, Object> snapshotOf(PricingHistoryInput.Inquiry in) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", in.id());
        map.put("version", versionOf(in.version()));
        map.put("customerId", in.customerId());
        map.put("customerName", OaTexts.text(in.customerName()));
        map.put("bizDate", PricingHistoryMapping.dateText(in.bizDate()));
        map.put("stage", OaTexts.text(in.stage()));
        map.put("dataType", OaTexts.text(in.dataType()));
        map.put("unit", OaTexts.text(in.unit()));
        map.put("queue", OaTexts.text(in.queue()));
        map.put("quotePrice", in.quotePrice());
        map.put("quoteAmount", in.quoteAmount());
        map.put("conditions", OaJsonb.readAnyList(in.conditionsJson()));
        map.put("rawNote", OaTexts.text(in.rawNote()));
        map.put("source", OaTexts.text(in.source()));
        map.put("status", in.status());
        map.put("projectId", in.projectId());
        map.put("lostReason", OaTexts.text(in.lostReason()));
        map.put("attachments", OaJsonb.readAnyList(in.attachmentsJson()));
        map.put("action", OaTexts.text(in.action()));
        return map;
    }

    private static int versionOf(Integer version) {
        return version == null ? 1 : version;
    }

    private static String versionTag(Integer version) {
        return "v" + versionOf(version);
    }
}
