package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.pricinghistory.mapper.PricingHistoryRefMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 供应商参考价历史沉淀小件 (区间比较/解析/引用键单点), 供写支撑复用. */
final class PricingHistorySupplierValueSupport {

    private PricingHistorySupplierValueSupport() {
    }

    static String supplierNameOf(PricingHistoryRefMapper refMapper, Long supplierId) {
        PricingHistoryRefMapper.SupplierRef ref = supplierId == null ? null : refMapper.supplier(supplierId);
        return ref == null ? "" : OaTexts.text(ref.name());
    }

    static LocalDate bizDateOf(String from, LocalDate fallback) {
        LocalDate parsed = OaTime.parseDate(from);
        return parsed != null ? parsed : (fallback != null ? fallback : OaTime.today());
    }

    static LocalDateTime effectiveAtOf(String from, LocalDate fallback) {
        LocalDate parsed = OaTime.parseDate(from);
        return PricingHistoryEntitySupport.effectiveAt(parsed != null ? parsed
                : (fallback != null ? fallback : OaTime.today()));
    }

    static PricingHistoryInput.SupplierRange rangeOf(List<PricingHistoryInput.SupplierRange> ranges,
            PricingHistoryInput.SupplierRange target) {
        for (PricingHistoryInput.SupplierRange range : ranges) {
            if (OaTexts.text(range.from()).equals(OaTexts.text(target.from()))
                    && OaTexts.text(range.to()).equals(OaTexts.text(target.to()))) {
                return range;
            }
        }
        return null;
    }

    static boolean sameRange(PricingHistoryInput.SupplierRange a, PricingHistoryInput.SupplierRange b) {
        return PricingHistoryEntitySupport.sameDecimal(parseDecimal(a.ap()), parseDecimal(b.ap()))
                && OaTexts.text(a.note()).equals(OaTexts.text(b.note()));
    }

    static BigDecimal parseDecimal(String raw) {
        String text = OaTexts.trim(raw);
        return OaTexts.hasText(text) ? new BigDecimal(text) : null;
    }

    static Map<String, Object> rangeMap(PricingHistoryInput.SupplierRange range) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("ap", parseDecimal(range.ap()));
        map.put("ar", parseDecimal(range.ar()));
        map.put("from", OaTexts.text(range.from()));
        map.put("to", OaTexts.text(range.to()));
        map.put("note", OaTexts.text(range.note()));
        return map;
    }

    static String rangeRef(Long supplierId, PricingHistoryInput.SupplierLine line,
            PricingHistoryInput.SupplierRange range) {
        return PricingHistoryConstants.LINE_REF_SUPPLIER_RANGE + valueOf(supplierId) + ":"
                + valueOf(line.executionDetailId()) + ":" + OaTexts.text(range.from()) + "~"
                + OaTexts.text(range.to());
    }

    static Map<String, PricingHistoryInput.SupplierLine> byKey(
            List<PricingHistoryInput.SupplierLine> lines) {
        Map<String, PricingHistoryInput.SupplierLine> out = new LinkedHashMap<>();
        for (PricingHistoryInput.SupplierLine line : safe(lines)) {
            out.put(lineKey(line), line);
        }
        return out;
    }

    static String lineKey(PricingHistoryInput.SupplierLine line) {
        if (line.executionDetailId() != null) {
            return "ed:" + line.executionDetailId();
        }
        return "combo:" + OaTexts.text(line.dataType()) + "|" + OaTexts.text(line.unit()) + "|"
                + OaTexts.text(line.stage()) + "|" + OaTexts.text(line.queue()) + "|"
                + OaTexts.text(line.remark());
    }

    static String valueOf(Long value) {
        return value == null ? "" : String.valueOf(value);
    }

    static <T> List<T> safe(List<T> list) {
        return list == null ? List.of() : list;
    }
}
