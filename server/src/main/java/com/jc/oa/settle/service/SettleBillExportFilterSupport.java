package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.nvl;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.TableMemoryFilterSupport;
import com.jc.oa.common.web.tablefilter.TableMemoryFilterSupport.ColumnAccessor;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleBillExportRequest;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 结算单导出内存表头筛选与排序适配器 (与前端 settle/index.vue billCols 列键与取值口径对齐)。
 */
final class SettleBillExportFilterSupport {

    private static final String FILE_MISSING = "缺";

    private SettleBillExportFilterSupport() {
    }

    private record BillRow(SettleBillEntity bill, String idText, String supText, int applyCount,
            String matsText, String batchText, BigDecimal batchSum, String stateText) {
    }

    static boolean hasStateColFilter(String colFiltersJson) {
        return OaTexts.hasText(colFiltersJson) && colFiltersJson.contains("\"state\"");
    }

    static List<SettleBillEntity> filterAndSort(List<SettleBillEntity> bills,
            Map<Long, String> sups, Map<Long, List<SettleApplyEntity>> applies,
            SettleBillExportRequest req) {
        if (req == null || (!OaTexts.hasText(req.colFilters()) && !OaTexts.hasText(req.sortKey()))) {
            return bills;
        }
        List<BillRow> rows = bills.stream().map(b -> toRow(b, sups, applies)).toList();
        List<BillRow> filtered = TableMemoryFilterSupport.filterAndSort(rows, buildRegistry(),
                Set.of(), req.colFilters(), req.sortKey(), req.sortDir(), buildAccessors());
        return filtered.stream().map(BillRow::bill).toList();
    }

    private static BillRow toRow(SettleBillEntity b, Map<Long, String> sups,
            Map<Long, List<SettleApplyEntity>> applies) {
        String idText = OaTexts.text(b.getCode())
                + (Boolean.TRUE.equals(b.getIsSupplement()) ? SettleConstants.GEN_SUPPLEMENT : EMPTY);
        int applyCount = applies.getOrDefault(b.getId(), List.of()).size();
        BigDecimal mid = nvl(b.getAmountMid());
        BigDecimal end = nvl(b.getAmountEnd());
        String note = OaTexts.text(b.getBatchNote());
        String batchText = fmtMoney(mid) + " / " + fmtMoney(end) + (note.isEmpty() ? EMPTY : " " + note);
        return new BillRow(b, idText, supLabel(b, sups), applyCount, matsSummary(b),
                batchText, mid.add(end), SettleMapping.billStateText(b.getStatus()));
    }

    private static String supLabel(SettleBillEntity b, Map<Long, String> sups) {
        String supText = sups.getOrDefault(b.getSupplierId(), EMPTY);
        if (!supText.isEmpty()) {
            return supText;
        }
        return String.format("S-%04d", b.getSupplierId() == null ? 0L : b.getSupplierId());
    }

    private static String matsSummary(SettleBillEntity b) {
        int stampCount = fileCount(b.getStampFiles(), b.getStampCount());
        int invCount = fileCount(b.getInvFiles(), b.getInvoiceCount());
        return "盖章件" + (stampCount > 0 ? stampCount + "份" : FILE_MISSING)
                + " · 发票" + (invCount > 0 ? invCount + "张" : FILE_MISSING);
    }

    private static int fileCount(String json, Integer fallback) {
        if (OaTexts.hasText(json)) {
            return OaJsonb.readList(json).size();
        }
        return fallback == null ? 0 : fallback;
    }

    private static String fmtMoney(BigDecimal val) {
        return new DecimalFormat("#,##0.##").format(val);
    }

    private static TableFilterRegistry buildRegistry() {
        return TableFilterRegistry.builder()
                .textCol("id", "id")
                .textCol("sup", "sup")
                .textCol("payer", "payer")
                .monthCol("payMonth", "payMonth")
                .numberCol("applies", "applies")
                .numberCol("amount", "amount")
                .textCol("batch", "batch")
                .textCol("mats", "mats")
                .textCol("payNote", "payNote")
                .textCol("state", "state")
                .build();
    }

    private static Map<String, ColumnAccessor<BillRow>> buildAccessors() {
        Map<String, ColumnAccessor<BillRow>> map = new LinkedHashMap<>();
        map.put("id", ColumnAccessor.scalar(BillRow::idText));
        map.put("sup", ColumnAccessor.scalar(BillRow::supText));
        map.put("payer", ColumnAccessor.scalar(r -> OaTexts.text(r.bill().getPayerName())));
        map.put("payMonth", ColumnAccessor.scalar(r -> OaTexts.text(r.bill().getPayMonth())));
        map.put("applies", ColumnAccessor.scalar(BillRow::applyCount));
        map.put("amount", ColumnAccessor.scalar(r -> nvl(r.bill().getAmount())));
        map.put("batch", ColumnAccessor.scalarWithText(BillRow::batchSum, BillRow::batchText));
        map.put("mats", ColumnAccessor.scalar(BillRow::matsText));
        map.put("payNote", ColumnAccessor.scalar(r -> OaTexts.text(r.bill().getPayNote())));
        map.put("state", ColumnAccessor.scalar(BillRow::stateText));
        return map;
    }
}
