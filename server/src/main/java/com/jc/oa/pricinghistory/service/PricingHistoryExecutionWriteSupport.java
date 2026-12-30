package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.pricinghistory.entity.PricingHistoryEntity;
import com.jc.oa.pricinghistory.mapper.PricingHistoryRefMapper;
import com.jc.oa.pricinghistory.mapper.PricingHistoryRefMapper.DetailRef;
import com.jc.oa.pricinghistory.mapper.PricingHistoryRefMapper.SupplierRowRef;
import com.jc.oa.pricinghistory.mapping.PricingHistoryMapping;
import com.jc.oa.pricinghistory.service.PricingHistoryContextSupport.Context;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 执行侧 (供应商) 结算申请历史计价沉淀 (ticket 06): 提交/审批/结算各节点自动留档,
 * 完整保留客户计价行归属、执行参考价与适用期间/取价依据、执行结算单价、完成量、人工覆盖、
 * 系数、奖惩、最终金额与未提前舍入的计算依据; 旧行缺少参考价/归属时显式标缺, 不用现价补填.
 */
@Component
@RequiredArgsConstructor
public class PricingHistoryExecutionWriteSupport {

    private static final String KEY_AP = "ap";
    private static final String KEY_FROM = "from";
    private static final String KEY_TO = "to";

    private final PricingHistoryContextSupport contextSupport;
    private final PricingHistoryRefMapper refMapper;
    private final PricingHistoryAppendSupport appendSupport;

    private record Basis(BigDecimal refPrice, String basis, LocalDate from, LocalDate to,
            List<String> extraMissing) {
    }

    public void record(PricingHistoryInput.ExecutionSettlement input) {
        Context ctx = contextSupport.ofProject(input.projectId());
        for (PricingHistoryInput.ExecutionSettlementLine line : safe(input.lines())) {
            appendSupport.append(lineEntity(input, ctx, line));
        }
    }

    private PricingHistoryEntity lineEntity(PricingHistoryInput.ExecutionSettlement input, Context ctx,
            PricingHistoryInput.ExecutionSettlementLine line) {
        DetailRef detail = line.combinationRowId() == null ? null
                : refMapper.executionDetail(line.combinationRowId());
        Long customerPricingId = line.customerPricingId() != null ? line.customerPricingId()
                : (detail == null ? null : detail.customerPricingId());
        String code = OaTexts.text(input.applyCode());
        LocalDate bizDate = input.settledOn() != null ? input.settledOn() : OaTime.today();
        Basis basis = resolveBasis(input, line, bizDate);
        String lineRef = PricingHistoryConstants.LINE_REF_EXECUTION_SETTLEMENT_LINE + valueOf(line.id());
        String dedup = dedupKey(input, line, lineRef);
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_EXECUTION_SETTLEMENT, PricingHistoryConstants.DOC_SETTLE_APPLY,
                input.applyId(), code, lineRef, versionOf(input.version()), dedup);
        contextSupport.apply(e, ctx);
        applyHeader(e, input, basis, bizDate);
        applyDetail(e, line, detail, customerPricingId);
        e.setPriceBasis(basis.basis());
        e.setExecRefPrice(basis.refPrice());
        e.setMissing(PricingHistoryEntitySupport.missingJson(missingOf(input, ctx, line,
                customerPricingId, basis)));
        e.setCalcBasis(OaTexts.hasText(line.calcBasisJson()) ? line.calcBasisJson() : "{}");
        e.setSnapshot(PricingHistoryEntitySupport.json(snapshotOf(input, line, detail, basis)));
        return e;
    }

    private static void applyHeader(PricingHistoryEntity e, PricingHistoryInput.ExecutionSettlement input,
            Basis basis, LocalDate bizDate) {
        e.setCounterpartyId(input.supplierId());
        e.setCounterpartyName(OaTexts.text(input.supplierName()));
        e.setSupplierId(input.supplierId());
        e.setSupplierName(OaTexts.text(input.supplierName()));
        e.setBizDate(bizDate);
        e.setPeriod(OaTexts.text(input.period()));
        e.setApplicableFrom(basis.from());
        e.setApplicableTo(basis.to());
        e.setChangeReason(OaTexts.text(input.reason()));
    }

    private static void applyDetail(PricingHistoryEntity e, PricingHistoryInput.ExecutionSettlementLine line,
            DetailRef detail, Long customerPricingId) {
        e.setStage(detail == null ? "" : OaTexts.text(detail.stage()));
        e.setDataType(OaTexts.firstNonBlank(line.dataType(), detail == null ? "" : detail.dataType()));
        e.setUnit(OaTexts.firstNonBlank(line.unit(), detail == null ? "" : detail.unit()));
        e.setQueue(OaTexts.firstNonBlank(line.queue(), detail == null ? "" : detail.queue()));
        e.setRawNote(OaTexts.text(line.remark()));
        e.setCustomerPricingId(customerPricingId);
        e.setExecutionDetailId(line.combinationRowId());
        e.setExecRefPrice(line.listPrice());
        e.setExecSettlePrice(line.price());
        e.setQty(line.qty());
        e.setManualOverride(Boolean.TRUE.equals(line.amountEdited()));
        e.setCoef(line.coef());
        e.setBonus(line.bonus());
        e.setFinalAmount(line.finalAmount());
    }

    private static String dedupKey(PricingHistoryInput.ExecutionSettlement input,
            PricingHistoryInput.ExecutionSettlementLine line, String lineRef) {
        return String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_EXECUTION_SETTLEMENT, PricingHistoryConstants.DOC_SETTLE_APPLY,
                String.valueOf(input.applyId()), lineRef, "v" + versionOf(input.version()),
                "s" + OaTexts.text(input.status()), "e" + OaTexts.text(input.event()));
    }

    private Basis resolveBasis(PricingHistoryInput.ExecutionSettlement input,
            PricingHistoryInput.ExecutionSettlementLine line, LocalDate bizDate) {
        if (line.listPrice() == null) {
            return new Basis(null, PricingHistoryConstants.BASIS_UNKNOWN, null, null,
                    List.of(PricingHistoryConstants.MISSING_EXEC_REF_PRICE,
                            PricingHistoryConstants.MISSING_PRICE_SOURCE));
        }
        LocalDate refDate = referenceDate(input.period(), bizDate);
        Basis fromSupplier = matchSupplierRange(input, line, refDate);
        if (fromSupplier != null) {
            return fromSupplier;
        }
        DetailRef detail = line.combinationRowId() == null ? null
                : refMapper.executionDetail(line.combinationRowId());
        if (detail != null && PricingHistoryEntitySupport.sameDecimal(detail.apPrice(), line.listPrice())) {
            return new Basis(line.listPrice(), PricingHistoryConstants.BASIS_PROJECT_REF, null, null,
                    List.of());
        }
        return new Basis(line.listPrice(), PricingHistoryConstants.BASIS_SETTLEMENT_HISTORY, null, null,
                List.of(PricingHistoryConstants.MISSING_PRICE_SOURCE));
    }

    private Basis matchSupplierRange(PricingHistoryInput.ExecutionSettlement input,
            PricingHistoryInput.ExecutionSettlementLine line, LocalDate refDate) {
        if (input.supplierId() == null || line.combinationRowId() == null) {
            return null;
        }
        SupplierRowRef row = refMapper.supplierRow(input.projectId(), input.supplierId(),
                line.combinationRowId());
        if (row == null) {
            return null;
        }
        for (Map<String, Object> range : OaJsonb.readList(row.ranges())) {
            LocalDate from = OaTime.parseDate(OaTexts.text(range.get(KEY_FROM)));
            LocalDate to = OaTime.parseDate(OaTexts.text(range.get(KEY_TO)));
            if (!covers(from, to, refDate)) {
                continue;
            }
            BigDecimal ap = decimalOf(range.get(KEY_AP));
            if (!PricingHistoryEntitySupport.sameDecimal(ap, line.listPrice())) {
                continue;
            }
            return new Basis(line.listPrice(), PricingHistoryConstants.BASIS_SUPPLIER_RANGE, from, to,
                    List.of());
        }
        return null;
    }

    private static boolean covers(LocalDate from, LocalDate to, LocalDate date) {
        if (date == null) {
            return true;
        }
        boolean after = from == null || !date.isBefore(from);
        boolean before = to == null || !date.isAfter(to);
        return after && before;
    }

    private static LocalDate referenceDate(String period, LocalDate fallback) {
        String text = OaTexts.trim(period);
        try {
            if (text.length() >= 7) {
                return YearMonth.parse(text.substring(0, 7)).atDay(1);
            }
        } catch (RuntimeException ignored) {
            // swallow-ok: 期间文本非标准 YYYY-MM 时回落业务日期作参考日
            return fallback;
        }
        return fallback;
    }

    private List<String> missingOf(PricingHistoryInput.ExecutionSettlement input, Context ctx,
            PricingHistoryInput.ExecutionSettlementLine line, Long customerPricingId, Basis basis) {
        List<String> missing = new ArrayList<>();
        contextSupport.addMissing(missing, ctx);
        if (input.projectName() != null && !OaTexts.hasText(ctx.projectName()) && input.projectId() != null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_PROJECT);
        }
        if (customerPricingId == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_CUSTOMER_PRICING);
        }
        if (line.combinationRowId() == null) {
            PricingHistoryContextSupport.add(missing, PricingHistoryConstants.MISSING_OWNERSHIP);
        }
        for (String extra : basis.extraMissing()) {
            PricingHistoryContextSupport.add(missing, extra);
        }
        return missing;
    }

    private static Map<String, Object> snapshotOf(PricingHistoryInput.ExecutionSettlement input,
            PricingHistoryInput.ExecutionSettlementLine line, DetailRef detail, Basis basis) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("applyId", input.applyId());
        map.put("applyCode", OaTexts.text(input.applyCode()));
        map.put("status", input.status());
        map.put("event", OaTexts.text(input.event()));
        map.put("version", versionOf(input.version()));
        map.put("period", OaTexts.text(input.period()));
        map.put("payMonth", OaTexts.text(input.payMonth()));
        map.put("supplierId", input.supplierId());
        map.put("supplierName", OaTexts.text(input.supplierName()));
        map.put("line", lineSnapshot(line));
        map.put("executionDetailDoneQty", detail == null ? null : detail.doneQty());
        map.put("basis", basis.basis());
        map.put("applicableFrom", PricingHistoryMapping.dateText(basis.from()));
        map.put("applicableTo", PricingHistoryMapping.dateText(basis.to()));
        map.put("reason", OaTexts.text(input.reason()));
        return map;
    }

    private static Map<String, Object> lineSnapshot(PricingHistoryInput.ExecutionSettlementLine line) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", line.id());
        map.put("combinationRowId", line.combinationRowId());
        map.put("customerPricingId", line.customerPricingId());
        map.put("dataType", OaTexts.text(line.dataType()));
        map.put("unit", OaTexts.text(line.unit()));
        map.put("queue", OaTexts.text(line.queue()));
        map.put("pricingRemark", OaTexts.text(line.pricingRemark()));
        map.put("remark", OaTexts.text(line.remark()));
        map.put("qty", line.qty());
        map.put("price", line.price());
        map.put("amount", line.amount());
        map.put("bonus", line.bonus());
        map.put("coef", line.coef());
        map.put("listPrice", line.listPrice());
        map.put("priceEdited", line.priceEdited());
        map.put("amountEdited", line.amountEdited());
        map.put("finalAmount", line.finalAmount());
        map.put("calcBasis", OaJsonb.readMap(line.calcBasisJson()));
        return map;
    }

    private static BigDecimal decimalOf(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal dec) {
            return dec;
        }
        String text = OaTexts.trim(String.valueOf(value));
        return OaTexts.hasText(text) ? new BigDecimal(text) : null;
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
