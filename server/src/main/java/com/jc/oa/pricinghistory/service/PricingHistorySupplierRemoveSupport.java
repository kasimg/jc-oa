package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.pricinghistory.entity.PricingHistoryEntity;
import com.jc.oa.pricinghistory.mapping.PricingHistoryMapping;
import com.jc.oa.pricinghistory.service.PricingHistoryContextSupport.Context;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.safe;
import static com.jc.oa.pricinghistory.service.PricingHistorySupplierValueSupport.valueOf;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 解除供应商挂载台账事件 (ADR-0014): 无价行也留一行 supplier_removed, 不让移除在台账里静默. */
@Component
@RequiredArgsConstructor
class PricingHistorySupplierRemoveSupport {

    private final PricingHistoryContextSupport contextSupport;
    private final PricingHistoryAppendSupport appendSupport;

    void append(PricingHistoryInput.Supplier input, Context ctx, String supName) {
        String dedup = String.join(PricingHistoryEntitySupport.SEP, PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_SUPPLIER_REMOVED, valueOf(input.supplierId()),
                valueOf(input.projectId()), PricingHistoryMapping.stamp());
        PricingHistoryEntity e = PricingHistoryEntitySupport.base(PricingHistoryConstants.SIDE_EXECUTION,
                PricingHistoryConstants.KIND_SUPPLIER_REMOVED, PricingHistoryConstants.DOC_PROJECT_PRICING,
                input.projectId(), ctx.projectCode(), "supplier:" + valueOf(input.supplierId()), 1, dedup);
        contextSupport.apply(e, ctx);
        e.setCounterpartyId(input.supplierId());
        e.setCounterpartyName(supName);
        e.setSupplierId(input.supplierId());
        e.setSupplierName(supName);
        e.setBizDate(OaTime.today());
        e.setChangeReason(OaTexts.trim(input.reason()));
        e.setSnapshot(PricingHistoryEntitySupport.json(Map.of("removedLines", safe(input.beforeLines()).size())));
        appendSupport.append(e);
    }
}
