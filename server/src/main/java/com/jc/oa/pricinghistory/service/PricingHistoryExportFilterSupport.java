package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.TableMemoryFilterSupport;
import com.jc.oa.common.web.tablefilter.TableMemoryFilterSupport.ColumnAccessor;
import com.jc.oa.pricinghistory.dto.PricingHistoryExportRequest;
import com.jc.oa.pricinghistory.dto.PricingHistoryView;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 历史计价台账导出内存表头筛选与排序适配器 (与前端 pricinghistory/index.vue 列键对齐)。
 */
final class PricingHistoryExportFilterSupport {

    private PricingHistoryExportFilterSupport() {
    }

    static List<PricingHistoryView> filterAndSort(List<PricingHistoryView> rows,
            Set<String> hidden, PricingHistoryExportRequest req) {
        if (!OaTexts.hasText(req.colFilters()) && !OaTexts.hasText(req.sortKey())) {
            return rows;
        }
        return TableMemoryFilterSupport.filterAndSort(rows, buildRegistry(), hidden,
                req.colFilters(), req.sortKey(), req.sortDir(), buildAccessors());
    }

    private static TableFilterRegistry buildRegistry() {
        return TableFilterRegistry.builder()
                .dateCol("bizDate", "bizDate")
                .textCol("sideText", "sideText")
                .textCol("entryKindText", "entryKindText")
                .textCol("projectCode", "projectCode")
                .textCol("customerName", "customerName")
                .textCol("supplierName", "supplierName")
                .textCol("baseName", "baseName")
                .textCol("stage", "stage")
                .textCol("dataType", "dataType")
                .textCol("unit", "unit")
                .textCol("queue", "queue")
                .numberCol("arPrice", "arPrice")
                .numberCol("estQty", "estQty")
                .numberCol("customerAmount", "customerAmount")
                .numberCol("execRefPrice", "execRefPrice")
                .numberCol("execSettlePrice", "execSettlePrice")
                .numberCol("qty", "qty")
                .numberCol("coef", "coef")
                .numberCol("bonus", "bonus")
                .numberCol("finalAmount", "finalAmount")
                .numberCol("priceBefore", "priceBefore")
                .numberCol("priceAfter", "priceAfter")
                .dateCol("effectiveAt", "effectiveAt")
                .textCol("operatorName", "operatorName")
                .textCol("changeReason", "changeReason")
                .textCol("bizDateRaw", "bizDateRaw")
                .textCol("sourceDocCode", "sourceDocCode")
                .build();
    }

    private static Map<String, ColumnAccessor<PricingHistoryView>> buildAccessors() {
        Map<String, ColumnAccessor<PricingHistoryView>> map = new LinkedHashMap<>();
        map.put("bizDate", ColumnAccessor.scalar(r -> OaTexts.text(r.bizDate())));
        map.put("sideText", ColumnAccessor.scalar(
                r -> OaTexts.hasText(r.sideText()) ? r.sideText() : OaTexts.text(r.side())));
        map.put("entryKindText", ColumnAccessor.scalar(
                r -> OaTexts.hasText(r.entryKindText()) ? r.entryKindText() : OaTexts.text(r.entryKind())));
        map.put("projectCode", ColumnAccessor.scalar(r -> OaTexts.text(r.projectCode())));
        map.put("customerName", ColumnAccessor.scalar(
                r -> OaTexts.hasText(r.customerName()) ? r.customerName() : OaTexts.text(r.counterpartyName())));
        map.put("supplierName", ColumnAccessor.scalar(r -> OaTexts.text(r.supplierName())));
        map.put("baseName", ColumnAccessor.scalar(r -> OaTexts.text(r.baseName())));
        map.put("stage", ColumnAccessor.scalar(r -> OaTexts.text(r.stage())));
        map.put("dataType", ColumnAccessor.scalar(r -> OaTexts.text(r.dataType())));
        map.put("unit", ColumnAccessor.scalar(r -> OaTexts.text(r.unit())));
        map.put("queue", ColumnAccessor.scalar(r -> OaTexts.text(r.queue())));
        map.put("arPrice", ColumnAccessor.scalar(PricingHistoryView::arPrice));
        map.put("estQty", ColumnAccessor.scalar(PricingHistoryView::estQty));
        map.put("customerAmount", ColumnAccessor.scalar(PricingHistoryView::customerAmount));
        map.put("execRefPrice", ColumnAccessor.scalar(PricingHistoryView::execRefPrice));
        map.put("execSettlePrice", ColumnAccessor.scalar(PricingHistoryView::execSettlePrice));
        map.put("qty", ColumnAccessor.scalar(PricingHistoryView::qty));
        map.put("coef", ColumnAccessor.scalar(PricingHistoryView::coef));
        map.put("bonus", ColumnAccessor.scalar(PricingHistoryView::bonus));
        map.put("finalAmount", ColumnAccessor.scalar(PricingHistoryView::finalAmount));
        map.put("priceBefore", ColumnAccessor.scalar(PricingHistoryView::priceBefore));
        map.put("priceAfter", ColumnAccessor.scalar(PricingHistoryView::priceAfter));
        map.put("effectiveAt", ColumnAccessor.scalar(
                r -> OaTexts.hasText(r.effectiveAt()) ? r.effectiveAt() : OaTexts.text(r.bizDate())));
        map.put("operatorName", ColumnAccessor.scalar(r -> OaTexts.text(r.operatorName())));
        map.put("changeReason", ColumnAccessor.scalar(r -> OaTexts.text(r.changeReason())));
        map.put("bizDateRaw", ColumnAccessor.scalar(r -> OaTexts.text(r.rawNote())));
        map.put("sourceDocCode", ColumnAccessor.scalar(r -> OaTexts.hasText(r.sourceDocKindText())
                ? r.sourceDocKindText() + " " + OaTexts.text(r.sourceDocCode())
                : OaTexts.text(r.sourceDocCode())));
        return map;
    }
}
