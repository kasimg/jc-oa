package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.pricinghistory.entity.PricingHistoryEntity;
import com.jc.oa.pricinghistory.mapping.PricingHistoryMapping;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 客户结算期历史计价沉淀 (ticket 06): 明细模式按期快照各行客户结算单价/数量/金额,
 * 含税总额模式仅标总额 (不补造/反推客户结算单价与数量); 更正按版本追加, 旧版本保留.
 * 仅使用结算期保存时的归属快照, 不查询当前项目配置回填旧记录.
 */
@Component
@RequiredArgsConstructor
public class PricingHistoryCustomerWriteSupport {

    private static final String MODE_GROSS = "gross";

    private final PricingHistoryAppendSupport appendSupport;

    public void record(PricingHistoryInput.CustomerSettlement input) {
        if (MODE_GROSS.equals(OaTexts.trim(input.mode()))) {
            appendSupport.append(grossEntity(input));
            return;
        }
        for (PricingHistoryInput.CustomerSettlementLine line : safe(input.lines())) {
            appendSupport.append(lineEntity(input, line));
        }
    }

    private PricingHistoryEntity grossEntity(PricingHistoryInput.CustomerSettlement input) {
        int version = versionOf(input.version());
        String code = PricingHistoryConstants.CUSTOMER_SETTLEMENT_CODE_PREFIX + input.id();
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_CUSTOMER,
                PricingHistoryConstants.KIND_CUSTOMER_GROSS, PricingHistoryConstants.DOC_CUSTOMER_SETTLEMENT,
                String.valueOf(input.id()), PricingHistoryConstants.LINE_REF_GROSS, "v" + version);
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_CUSTOMER,
                PricingHistoryConstants.KIND_CUSTOMER_GROSS, PricingHistoryConstants.DOC_CUSTOMER_SETTLEMENT,
                input.id(), code, PricingHistoryConstants.LINE_REF_GROSS, version, dedup);
        applyHeader(e, input);
        e.setCustomerAmount(input.amountTotal());
        e.setPriceBasis("");
        List<String> missing = baseMissing(input);
        PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_QTY);
        PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_CUSTOMER_SETTLE_PRICE);
        PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_CUSTOMER_PRICING);
        e.setMissing(PricingHistoryEntitySupport.missingJson(missing));
        Map<String, Object> snap = headerSnapshot(input);
        snap.put("settlementMode", MODE_GROSS);
        snap.put("grossTotal", input.amountTotal());
        snap.put("lineCount", 0);
        e.setSnapshot(PricingHistoryEntitySupport.json(snap));
        return e;
    }

    private PricingHistoryEntity lineEntity(PricingHistoryInput.CustomerSettlement input,
            PricingHistoryInput.CustomerSettlementLine line) {
        int version = versionOf(input.version());
        String code = PricingHistoryConstants.CUSTOMER_SETTLEMENT_CODE_PREFIX + input.id();
        String lineRef = PricingHistoryConstants.LINE_REF_CUSTOMER_SETTLEMENT_LINE + valueOf(line.id());
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_CUSTOMER,
                PricingHistoryConstants.KIND_CUSTOMER_SETTLEMENT,
                PricingHistoryConstants.DOC_CUSTOMER_SETTLEMENT, String.valueOf(input.id()), lineRef,
                "v" + version);
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_CUSTOMER,
                PricingHistoryConstants.KIND_CUSTOMER_SETTLEMENT,
                PricingHistoryConstants.DOC_CUSTOMER_SETTLEMENT, input.id(), code, lineRef, version, dedup);
        applyHeader(e, input);
        applyLineFields(e, line);
        e.setCustomerPricingId(line.customerPricingId());
        e.setArPrice(line.arPrice());
        e.setQty(line.qty());
        e.setCustomerAmount(line.amount());
        e.setPriceBasis(PricingHistoryEntitySupport.reasonOr(line.pricingRemark(), ""));
        List<String> missing = baseMissing(input);
        if (line.customerPricingId() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_CUSTOMER_PRICING);
        }
        if (line.arPrice() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_CUSTOMER_SETTLE_PRICE);
        }
        if (line.qty() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_QTY);
        }
        e.setMissing(PricingHistoryEntitySupport.missingJson(missing));
        if (OaTexts.hasText(line.calcBasisJson())) {
            e.setCalcBasis(line.calcBasisJson());
        }
        Map<String, Object> snap = headerSnapshot(input);
        snap.put("settlementMode", "detail");
        snap.put("line", lineSnapshot(line));
        e.setSnapshot(PricingHistoryEntitySupport.json(snap));
        return e;
    }

    private static void applyHeader(PricingHistoryEntity e, PricingHistoryInput.CustomerSettlement input) {
        e.setPeriod(OaTexts.text(input.period()));
        e.setBizDate(bizDateOf(input));
        e.setApplicableFrom(input.startOn());
        e.setApplicableTo(input.endOn());
        e.setCounterpartyId(input.customerId());
        e.setCounterpartyName(OaTexts.text(input.customerName()));
        e.setCustomerId(input.customerId());
        e.setCustomerName(OaTexts.text(input.customerName()));
        e.setProjectId(input.projectId());
        e.setProjectCode(OaTexts.text(input.projectCode()));
        e.setProjectName(OaTexts.text(input.projectName()));
        e.setIndustry(OaTexts.text(input.industry()));
        e.setOwner(OaTexts.text(input.owner()));
        e.setPm(OaTexts.text(input.pm()));
        e.setOperatorName(PricingHistoryEntitySupport.operator());
        e.setChangeReason(OaTexts.text(input.reason()));
    }

    private static void applyLineFields(PricingHistoryEntity e,
            PricingHistoryInput.CustomerSettlementLine line) {
        e.setStage(OaTexts.text(line.stage()));
        e.setDataType(OaTexts.text(line.dataType()));
        e.setUnit(OaTexts.text(line.unit()));
        e.setQueue(OaTexts.text(line.queue()));
        e.setRawNote(OaTexts.firstNonBlank(line.pricingRemark(), line.remark()));
        e.setCoef(line.coef());
        e.setBonus(line.bonus());
        e.setFinalAmount(line.finalAmount());
    }

    private static List<String> baseMissing(PricingHistoryInput.CustomerSettlement input) {
        List<String> missing = new ArrayList<>();
        if (input.projectId() == null && !OaTexts.hasText(input.projectCode())) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_PROJECT);
        }
        if (!OaTexts.hasText(input.industry())) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_INDUSTRY);
        }
        if (!OaTexts.hasText(input.owner())) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_OWNER);
        }
        if (input.customerId() == null && !OaTexts.hasText(input.customerName())) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_CUSTOMER_ARCHIVE);
        }
        if (input.startOn() == null || input.endOn() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_APPLICABLE_PERIOD);
        }
        return missing;
    }

    private static LocalDate bizDateOf(PricingHistoryInput.CustomerSettlement input) {
        if (input.endOn() != null) {
            return input.endOn();
        }
        return input.startOn();
    }

    private static Map<String, Object> headerSnapshot(PricingHistoryInput.CustomerSettlement input) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", input.id());
        map.put("version", versionOf(input.version()));
        map.put("projectId", input.projectId());
        map.put("projectCode", OaTexts.text(input.projectCode()));
        map.put("projectName", OaTexts.text(input.projectName()));
        map.put("period", OaTexts.text(input.period()));
        map.put("startOn", PricingHistoryMapping.dateText(input.startOn()));
        map.put("endOn", PricingHistoryMapping.dateText(input.endOn()));
        map.put("amountTotal", input.amountTotal());
        map.put("customerId", input.customerId());
        map.put("customerName", OaTexts.text(input.customerName()));
        map.put("industry", OaTexts.text(input.industry()));
        map.put("owner", OaTexts.text(input.owner()));
        map.put("pm", OaTexts.text(input.pm()));
        map.put("correction", input.correction());
        map.put("reason", OaTexts.text(input.reason()));
        return map;
    }

    private static Map<String, Object> lineSnapshot(PricingHistoryInput.CustomerSettlementLine line) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", line.id());
        map.put("customerPricingId", line.customerPricingId());
        map.put("pricingKey", OaTexts.text(line.pricingKey()));
        map.put("customerStageId", OaTexts.text(line.customerStageId()));
        map.put("customerStageName", OaTexts.text(line.customerStageName()));
        map.put("stage", OaTexts.text(line.stage()));
        map.put("dataType", OaTexts.text(line.dataType()));
        map.put("unit", OaTexts.text(line.unit()));
        map.put("queue", OaTexts.text(line.queue()));
        map.put("pricingRemark", OaTexts.text(line.pricingRemark()));
        map.put("arPrice", line.arPrice());
        map.put("qty", line.qty());
        map.put("amount", line.amount());
        map.put("coef", line.coef());
        map.put("bonus", line.bonus());
        map.put("finalAmount", line.finalAmount());
        map.put("remark", OaTexts.text(line.remark()));
        return map;
    }

    private static int versionOf(Integer version) {
        return version == null ? 1 : version;
    }

    private static String valueOf(Long value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static <T> List<T> safe(List<T> list) {
        return list == null ? List.of() : list;
    }
}
