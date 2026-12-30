package com.jc.oa.project.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.entity.PrjPricingEntity;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * 调价原因校验 (ADR-0013): 首次填写承接单价/执行参考价可直接保存; 变更已有报价必须提交真实原因.
 * 队列/备注等其他计价变更原因选填, 不在此拦截.
 */
@Component
public class ProjectPricingChangeValidator {

    /** 项目客户计价行/执行计价明细发生调价且未填原因 → PRJ-0078 */
    public void requireProjectReason(List<PricingHistoryInput.CustomerLine> beforeCustomer,
            List<PricingHistoryInput.CustomerLine> afterCustomer,
            List<PricingHistoryInput.ExecDetail> beforeExec,
            List<PricingHistoryInput.ExecDetail> afterExec, String reason) {
        if (OaTexts.hasText(reason)) {
            return;
        }
        if (customerPriceChanged(beforeCustomer, afterCustomer) || execPriceChanged(beforeExec, afterExec)) {
            throw ProjectErrorCode.PRICE_CHANGE_REASON_REQUIRED.of();
        }
    }

    /** 供应商执行参考价/区间发生变更且未填原因 → PRJ-0078 */
    public void requireSupplierReason(List<PricingHistoryInput.SupplierLine> before,
            List<PricingHistoryInput.SupplierLine> after, String reason) {
        if (!OaTexts.hasText(reason) && supplierPriceChanged(before, after)) {
            throw ProjectErrorCode.PRICE_CHANGE_REASON_REQUIRED.of();
        }
    }

    /** 基地执行参考价发生变更、清空或取消挂载已有报价且未填原因 → PRJ-0078 */
    public void requireBaseReason(List<PricingHistoryInput.BaseLine> before,
            List<PricingHistoryInput.BaseLine> after, String reason) {
        if (!OaTexts.hasText(reason) && basePriceChanged(baseMap(before), baseMap(after))) {
            throw ProjectErrorCode.PRICE_CHANGE_REASON_REQUIRED.of();
        }
    }

    private static boolean basePriceChanged(Map<String, PricingHistoryInput.BaseLine> old,
            Map<String, PricingHistoryInput.BaseLine> now) {
        for (Map.Entry<String, PricingHistoryInput.BaseLine> e : now.entrySet()) {
            PricingHistoryInput.BaseLine oldLine = old.get(e.getKey());
            if (oldLine != null && oldLine.apPrice() != null
                    && !sameDecimal(oldLine.apPrice(), e.getValue().apPrice())) {
                return true;
            }
        }
        return old.entrySet().stream().anyMatch(
                e -> !now.containsKey(e.getKey()) && e.getValue().apPrice() != null);
    }

    private static Map<String, PricingHistoryInput.BaseLine> baseMap(List<PricingHistoryInput.BaseLine> lines) {
        Map<String, PricingHistoryInput.BaseLine> out = new LinkedHashMap<>();
        for (PricingHistoryInput.BaseLine line : safe(lines)) {
            out.put(line.baseId() + ":" + line.executionDetailId(), line);
        }
        return out;
    }

    /** 已有供应商参考价/区间时, 新增/编辑/删除区间须填原因 */
    public void requireExistingPriceReason(boolean hasPrice, String reason) {
        if (hasPrice && !OaTexts.hasText(reason)) {
            throw ProjectErrorCode.PRICE_CHANGE_REASON_REQUIRED.of();
        }
    }

    /** 供应商挂载行是否已有有效参考价 (flat ap 或任一时段区间非空价) */
    public boolean hasReferencePrice(PrjPricingEntity item) {
        if (item.getApPrice() != null) {
            return true;
        }
        for (Map<String, Object> range : OaJsonb.readList(item.getRanges())) {
            if (hasPriceValue(range.get(ProjectConstants.AP))) {
                return true;
            }
        }
        return false;
    }

    private static boolean customerPriceChanged(List<PricingHistoryInput.CustomerLine> before,
            List<PricingHistoryInput.CustomerLine> after) {
        return priceChanged(before, after, PricingHistoryInput.CustomerLine::id,
                PricingHistoryInput.CustomerLine::arPrice);
    }

    private static boolean execPriceChanged(List<PricingHistoryInput.ExecDetail> before,
            List<PricingHistoryInput.ExecDetail> after) {
        return priceChanged(before, after, PricingHistoryInput.ExecDetail::id,
                PricingHistoryInput.ExecDetail::apPrice);
    }

    private static <T> boolean priceChanged(List<T> before, List<T> after,
            Function<T, Long> idOf, Function<T, BigDecimal> priceOf) {
        Map<Long, T> old = new LinkedHashMap<>();
        for (T line : safe(before)) {
            Long id = idOf.apply(line);
            if (id != null) {
                old.put(id, line);
            }
        }
        for (T line : safe(after)) {
            T oldLine = old.get(idOf.apply(line));
            if (oldLine != null && priceOf.apply(oldLine) != null
                    && !sameDecimal(priceOf.apply(oldLine), priceOf.apply(line))) {
                return true;
            }
        }
        return false;
    }

    private static boolean supplierPriceChanged(List<PricingHistoryInput.SupplierLine> before,
            List<PricingHistoryInput.SupplierLine> after) {
        Map<String, PricingHistoryInput.SupplierLine> old = supplierMap(before);
        Map<String, PricingHistoryInput.SupplierLine> now = supplierMap(after);
        for (Map.Entry<String, PricingHistoryInput.SupplierLine> e : now.entrySet()) {
            PricingHistoryInput.SupplierLine oldLine = old.get(e.getKey());
            if (oldLine != null && supplierLineChanged(oldLine, e.getValue())) {
                return true;
            }
        }
        for (Map.Entry<String, PricingHistoryInput.SupplierLine> e : old.entrySet()) {
            if (!now.containsKey(e.getKey()) && hasSupplierPrice(e.getValue())) {
                return true;
            }
        }
        return false;
    }

    private static boolean supplierLineChanged(PricingHistoryInput.SupplierLine old,
            PricingHistoryInput.SupplierLine now) {
        List<PricingHistoryInput.SupplierRange> oldRanges = safe(old.ranges());
        List<PricingHistoryInput.SupplierRange> newRanges = safe(now.ranges());
        if (newRanges.isEmpty()) {
            if (!oldRanges.isEmpty()) {
                return hasSupplierPrice(old);
            }
            return old.apPrice() != null && !sameDecimal(old.apPrice(), now.apPrice());
        }
        if (!hasSupplierPrice(old)) {
            return false;
        }
        return !sameRanges(oldRanges, newRanges)
                || (old.apPrice() != null && !sameDecimal(old.apPrice(), now.apPrice()));
    }

    private static boolean hasSupplierPrice(PricingHistoryInput.SupplierLine line) {
        if (line.apPrice() != null) {
            return true;
        }
        for (PricingHistoryInput.SupplierRange range : safe(line.ranges())) {
            if (parsePrice(range.ap()) != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameRanges(List<PricingHistoryInput.SupplierRange> oldRanges,
            List<PricingHistoryInput.SupplierRange> newRanges) {
        if (oldRanges.size() != newRanges.size()) {
            return false;
        }
        for (PricingHistoryInput.SupplierRange oldRange : oldRanges) {
            PricingHistoryInput.SupplierRange hit = null;
            for (PricingHistoryInput.SupplierRange newRange : newRanges) {
                if (rangeKey(oldRange).equals(rangeKey(newRange))) {
                    hit = newRange;
                    break;
                }
            }
            if (hit == null || !sameDecimal(parsePrice(oldRange.ap()), parsePrice(hit.ap()))) {
                return false;
            }
        }
        return true;
    }

    private static String rangeKey(PricingHistoryInput.SupplierRange range) {
        return OaTexts.text(range.from()) + "~" + OaTexts.text(range.to());
    }

    private static Map<String, PricingHistoryInput.SupplierLine> supplierMap(
            List<PricingHistoryInput.SupplierLine> lines) {
        Map<String, PricingHistoryInput.SupplierLine> out = new LinkedHashMap<>();
        for (PricingHistoryInput.SupplierLine line : safe(lines)) {
            String key = line.executionDetailId() != null ? "ed:" + line.executionDetailId()
                    : "combo:" + OaTexts.text(line.dataType()) + "|" + OaTexts.text(line.unit()) + "|"
                            + OaTexts.text(line.stage()) + "|" + OaTexts.text(line.queue()) + "|"
                            + OaTexts.text(line.remark());
            out.put(key, line);
        }
        return out;
    }

    private static boolean hasPriceValue(Object value) {
        if (value == null) {
            return false;
        }
        return OaTexts.hasText(String.valueOf(value));
    }

    private static BigDecimal parsePrice(String raw) {
        String text = OaTexts.trim(raw);
        return OaTexts.hasText(text) ? new BigDecimal(text) : null;
    }

    private static boolean sameDecimal(BigDecimal left, BigDecimal right) {
        if (left == null || right == null) {
            return left == right;
        }
        return left.compareTo(right) == 0;
    }

    private static <T> List<T> safe(List<T> list) {
        return list == null ? List.of() : list;
    }
}
