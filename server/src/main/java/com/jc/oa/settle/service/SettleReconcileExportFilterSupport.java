package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.TableMemoryFilterSupport;
import com.jc.oa.common.web.tablefilter.TableMemoryFilterSupport.ColumnAccessor;
import com.jc.oa.settle.SettleReconcileConstants;
import com.jc.oa.settle.dto.ReconcileExportRequest;
import com.jc.oa.settle.dto.ReconcileLedgerRowView;
import com.jc.oa.settle.service.SettleReconcileDashboardSupport.RowData;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 对账看板导出行内存表头筛选与排序适配器 (与前端 reconcile/index.vue 列键与取值口径对齐)。
 */
final class SettleReconcileExportFilterSupport {

    private static final String COL_MONTH = "month";
    private static final String COL_PROJ = "proj";
    private static final String COL_PROJ_NAME = "projectName";
    private static final String COL_CUSTOMER_SHORT = "customerShort";
    private static final String COL_INDUSTRY = "industry";
    private static final String COL_TAGS = "tags";
    private static final String COL_OWNER = "owner";
    private static final String COL_PM = "pm";
    private static final String COL_SETTLE_STATE = "customerSettlementState";
    private static final String COL_VERIFY = "pendingVerify";

    private static final Map<String, String> PENDING_LABELS = Map.of(
            SettleReconcileConstants.VERIFY_START, "开始日",
            SettleReconcileConstants.VERIFY_END, "结束日",
            SettleReconcileConstants.VERIFY_OWNER, "负责人",
            SettleReconcileConstants.VERIFY_CUSTOMER, "客户",
            SettleReconcileConstants.VERIFY_PROJECT, "项目",
            SettleReconcileConstants.VERIFY_INDUSTRY, "行业",
            SettleReconcileConstants.VERIFY_TAGS, "标签",
            SettleReconcileConstants.VERIFY_RECEIPT, "回款记录");

    private static final Set<String> GATED_MONEY = Set.of(
            "projectReceivable", "customerSettleMinusPaid", "dualDiff", "projectBalance");

    private SettleReconcileExportFilterSupport() {
    }

    static List<ReconcileLedgerRowView> filterAndSort(List<ReconcileLedgerRowView> rows,
            Set<String> hidden, ReconcileExportRequest req) {
        if (!OaTexts.hasText(req.colFilters()) && !OaTexts.hasText(req.sortKey())) {
            return rows;
        }
        List<RowData> prepared = rows.stream()
                .map(row -> SettleReconcileDashboardSupport.rowOf(row, hidden))
                .toList();
        Map<Integer, ReconcileLedgerRowView> byIdx = new LinkedHashMap<>();
        List<IndexedRow> indexed = new java.util.ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            byIdx.put(i, rows.get(i));
            indexed.add(new IndexedRow(i, prepared.get(i)));
        }
        List<IndexedRow> matched = TableMemoryFilterSupport.filterAndSort(
                indexed, buildRegistry(), hidden, req.colFilters(), req.sortKey(), req.sortDir(),
                buildAccessors());
        return matched.stream().map(r -> byIdx.get(r.index())).toList();
    }

    private record IndexedRow(int index, RowData data) {
    }

    private static TableFilterRegistry buildRegistry() {
        TableFilterRegistry.Builder b = TableFilterRegistry.builder()
                .monthCol(COL_MONTH, COL_MONTH)
                .textCol(COL_PROJ, COL_PROJ)
                .textCol(COL_PROJ_NAME, COL_PROJ_NAME)
                .textCol(COL_CUSTOMER_SHORT, COL_CUSTOMER_SHORT, Set.of(COL_CUSTOMER_SHORT))
                .textCol(COL_INDUSTRY, COL_INDUSTRY)
                .multiCol(COL_TAGS, COL_TAGS)
                .textCol(COL_OWNER, COL_OWNER)
                .textCol(COL_PM, COL_PM)
                .textCol(COL_SETTLE_STATE, COL_SETTLE_STATE)
                .textCol(COL_VERIFY, COL_VERIFY);
        for (String key : SettleReconcileDashboardSupport.FLOW_KEYS) {
            b.numberCol(key, key);
        }
        b.numberCol(SettleReconcileDashboardSupport.BALANCE_KEY,
                SettleReconcileDashboardSupport.BALANCE_KEY);
        return b.build();
    }

    private static Map<String, ColumnAccessor<IndexedRow>> buildAccessors() {
        Map<String, ColumnAccessor<IndexedRow>> map = new LinkedHashMap<>();
        map.put(COL_MONTH, ColumnAccessor.scalar(r -> r.data().month()));
        map.put(COL_PROJ, ColumnAccessor.scalar(r -> r.data().proj()));
        map.put(COL_PROJ_NAME, ColumnAccessor.scalar(r -> r.data().projectName()));
        map.put(COL_CUSTOMER_SHORT, ColumnAccessor.scalar(r -> r.data().customerLabel()));
        map.put(COL_INDUSTRY, ColumnAccessor.scalar(r -> r.data().industry()));
        map.put(COL_TAGS, ColumnAccessor.multi(
                r -> splitTags(r.data().tags()),
                r -> r.data().tags()));
        map.put(COL_OWNER, ColumnAccessor.scalar(r -> r.data().owner()));
        map.put(COL_PM, ColumnAccessor.scalar(r -> r.data().pm()));
        map.put(COL_SETTLE_STATE, ColumnAccessor.scalar(r -> settlementText(r.data())));
        map.put(COL_VERIFY, ColumnAccessor.scalar(r -> verifyText(r.data())));
        for (String key : SettleReconcileDashboardSupport.FLOW_KEYS) {
            map.put(key, ColumnAccessor.scalar(r -> moneyVal(r.data(), key)));
        }
        map.put(SettleReconcileDashboardSupport.BALANCE_KEY,
                ColumnAccessor.scalar(r -> moneyVal(r.data(), SettleReconcileDashboardSupport.BALANCE_KEY)));
        return map;
    }

    private static List<String> splitTags(String tags) {
        if (!OaTexts.hasText(tags)) {
            return List.of();
        }
        return java.util.Arrays.stream(tags.split("、"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static BigDecimal moneyVal(RowData row, String key) {
        if (GATED_MONEY.contains(key) && !row.customerSettled()) {
            return null;
        }
        return row.money().get(key);
    }

    private static String settlementText(RowData row) {
        if (!row.customerSettlementState().isEmpty()) {
            return row.customerSettlementState();
        }
        return row.customerSettled() ? SettleReconcileConstants.SETTLED
                : SettleReconcileConstants.UNSETTLED;
    }

    private static String verifyText(RowData row) {
        if (!row.needsVerify()) {
            return SettleReconcileConstants.VERIFIED;
        }
        List<String> labels = row.pendingVerify().stream()
                .map(k -> PENDING_LABELS.getOrDefault(k, k))
                .toList();
        return labels.isEmpty() ? SettleReconcileConstants.PENDING_VERIFY
                : SettleReconcileConstants.PENDING_VERIFY + "：" + String.join("、", labels);
    }
}
