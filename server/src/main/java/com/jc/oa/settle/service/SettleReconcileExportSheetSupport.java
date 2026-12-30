package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleReconcileConstants;
import com.jc.oa.settle.dto.SettleSupplierBalanceView;
import com.jc.oa.settle.service.SettleReconcileDashboardSupport.CustomerData;
import com.jc.oa.settle.service.SettleReconcileDashboardSupport.MoneyData;
import com.jc.oa.settle.service.SettleReconcileDashboardSupport.RowData;
import com.jc.oa.settle.service.SettleReconcileDashboardSupport.TrendData;
import com.jc.oa.settle.service.support.SettleReconcileExportXlsxSupport.SheetData;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 对账看板导出四 sheet 表头/行/合计装配 (ticket 09): 与 Web 看板同口径同列题名,
 * 隐藏列不入表头/行/合计; 供应商实际未付余额只在供应商 sheet 汇总.
 */
final class SettleReconcileExportSheetSupport {

    static final String SHEET_TREND = "月度趋势";
    static final String SHEET_CUSTOMER = "客户汇总";
    static final String SHEET_SUPPLIER = "供应商汇总";
    static final String SHEET_PROJECT = "项目明细";
    private static final String MONTH_TITLE = "月份";
    private static final String TOTAL = "合计";
    private static final String EMPTY_TITLE = "";  // 客户列隐藏时保留合计标签列位

    private static final List<MoneyCol> MONEY_COLS = List.of(
            new MoneyCol("projectReceivable", "项目应收", true),
            new MoneyCol("ourInvoiced", "我方开票金额", false),
            new MoneyCol("customerReceived", "客户回款", false),
            new MoneyCol("supplierPayable", "供应商应付", false),
            new MoneyCol("pendingTotal", "待结算金额", false),
            new MoneyCol("supplierPaid", "供应商实付(项目口径)", false),
            new MoneyCol("customerSettleMinusPaid", "客户结算减实付", true),
            new MoneyCol("receivedMinusPaid", "回款减实付", false),
            new MoneyCol("dualDiff", "双侧结算差额", true),
            new MoneyCol("otherPayable", "其他应付", false),
            new MoneyCol("projectPayable", "项目应付", false),
            new MoneyCol("internalBaseCost", "内部基地成本", false),
            new MoneyCol("projectBalance", "项目结余", true),
            new MoneyCol("projectUnsettled", "项目未付清结算金额", false));

    private static final List<MoneyCol> SUPPLIER_MONEY_COLS = List.of(
            new MoneyCol("settledTotal", "已结算申请金额", false),
            new MoneyCol("paidInPeriod", "本期实际付款", false),
            new MoneyCol("billUnpaidBalance", "结算单未付余额", false),
            new MoneyCol("unbilledSettled", "未成单已结算申请", false),
            new MoneyCol("formedUnpaid", "已成单未打款", false),
            new MoneyCol("partialRemaining", "部分付款剩余", false),
            new MoneyCol("actualUnpaidBalance", "供应商实际未付余额", false));

    private static final List<TextCol> SUPPLIER_TEXT_COLS = List.of(
            new TextCol("sup", "供应商编号"), new TextCol("supplierName", "供应商"),
            new TextCol("payer", "打款主体"));

    private static final Map<String, String> PENDING_LABELS = Map.of(
            SettleReconcileConstants.VERIFY_START, "开始日", SettleReconcileConstants.VERIFY_END, "结束日",
            SettleReconcileConstants.VERIFY_OWNER, "负责人", SettleReconcileConstants.VERIFY_CUSTOMER, "客户",
            SettleReconcileConstants.VERIFY_PROJECT, "项目", SettleReconcileConstants.VERIFY_INDUSTRY, "行业",
            SettleReconcileConstants.VERIFY_TAGS, "标签", SettleReconcileConstants.VERIFY_RECEIPT, "回款记录");

    private SettleReconcileExportSheetSupport() {
    }

    private record MoneyCol(String key, String title, boolean settledGated) { }
    private record TextCol(String key, String title) { }

    static List<SheetData> build(List<RowData> rows, Set<String> hidden,
            List<SettleSupplierBalanceView> suppliers, Set<String> supplierHidden) {
        return List.of(trendSheet(rows, hidden), customerSheet(rows, hidden),
                supplierSheet(suppliers, supplierHidden), projectSheet(rows, hidden));
    }

    private static List<MoneyCol> visibleMoneyCols(Set<String> hidden) {
        return MONEY_COLS.stream().filter(c -> !hidden.contains(c.key())).toList();
    }

    private static SheetData trendSheet(List<RowData> rows, Set<String> hidden) {
        List<MoneyCol> cols = visibleMoneyCols(hidden);
        List<String> headers = new ArrayList<>();
        headers.add(MONTH_TITLE);
        cols.forEach(c -> headers.add(c.title()));
        List<TrendData> trend = SettleReconcileDashboardSupport.trend(rows);
        List<List<Object>> out = new ArrayList<>();
        for (TrendData t : trend) {
            List<Object> line = new ArrayList<>();
            line.add(t.month());
            for (MoneyCol col : cols) {
                line.add(moneyCell(t.customerSettled(), col, t.money()));
            }
            out.add(line);
        }
        if (!trend.isEmpty()) {
            out.add(totalLine(TOTAL, cols, SettleReconcileDashboardSupport.trendTotal(rows)));
        }
        return new SheetData(SHEET_TREND, headers, out);
    }

    private static List<Object> totalLine(String first, List<MoneyCol> cols,
            MoneyData total) {
        List<Object> line = new ArrayList<>();
        line.add(first);
        for (MoneyCol col : cols) {
            line.add(total.get(col.key()));
        }
        return line;
    }

    private static boolean showsCustomer(Set<String> hidden) {
        return !hidden.contains("customerShort") || !hidden.contains("customerName");
    }

    private static SheetData customerSheet(List<RowData> rows, Set<String> hidden) {
        List<MoneyCol> cols = visibleMoneyCols(hidden);
        boolean customerCol = showsCustomer(hidden);
        List<String> headers = customerHeaders(cols, customerCol);
        List<CustomerData> customers = SettleReconcileDashboardSupport.customers(rows);
        List<List<Object>> out = new ArrayList<>();
        for (CustomerData c : customers) {
            out.add(customerLine(c, cols, customerCol));
        }
        if (!customers.isEmpty()) {
            out.add(customerTotalLine(rows, cols));
        }
        return new SheetData(SHEET_CUSTOMER, headers, out);
    }

    private static List<String> customerHeaders(List<MoneyCol> cols, boolean customerCol) {
        List<String> headers = new ArrayList<>();
        headers.add(customerCol ? "客户" : EMPTY_TITLE);
        headers.add("项目数");
        headers.add("客户结算");
        cols.forEach(c -> headers.add(c.title()));
        headers.add("核实状态");
        return headers;
    }

    private static List<Object> customerLine(CustomerData c, List<MoneyCol> cols,
            boolean customerCol) {
        List<Object> line = new ArrayList<>();
        line.add(customerCol ? c.label() : EMPTY_TITLE);
        line.add(c.projectCount());
        line.add(c.customerSettlementState());
        for (MoneyCol col : cols) {
            line.add(moneyCell(c.customerSettled(), col, c.money()));
        }
        line.add(verifyText(c.needsVerify(), List.of()));
        return line;
    }

    private static List<Object> customerTotalLine(List<RowData> rows, List<MoneyCol> cols) {
        MoneyData total = SettleReconcileDashboardSupport.customerTotal(rows);
        List<Object> line = new ArrayList<>();
        line.add(TOTAL);
        line.add((int) rows.stream().map(RowData::proj).distinct().count());
        line.add(null);
        for (MoneyCol col : cols) {
            line.add(total.get(col.key()));
        }
        line.add(null);
        return line;
    }

    private static SheetData supplierSheet(List<SettleSupplierBalanceView> rows, Set<String> hidden) {
        List<TextCol> textCols = SUPPLIER_TEXT_COLS.stream().filter(c -> !hidden.contains(c.key())).toList();
        List<MoneyCol> moneyCols = SUPPLIER_MONEY_COLS.stream()
                .filter(c -> !hidden.contains(c.key())).toList();
        List<String> headers = new ArrayList<>();
        textCols.forEach(c -> headers.add(c.title()));
        moneyCols.forEach(c -> headers.add(c.title()));
        List<List<Object>> out = new ArrayList<>();
        for (SettleSupplierBalanceView row : rows) {
            out.add(supplierLine(row, textCols, moneyCols));
        }
        if (!rows.isEmpty()) {
            out.add(supplierTotalLine(rows, textCols, moneyCols, hidden));
        }
        return new SheetData(SHEET_SUPPLIER, headers, out);
    }

    private static List<Object> supplierLine(SettleSupplierBalanceView row, List<TextCol> textCols,
            List<MoneyCol> moneyCols) {
        List<Object> line = new ArrayList<>();
        for (TextCol col : textCols) {
            line.add(textValue(row, col.key()));
        }
        for (MoneyCol col : moneyCols) {
            line.add(OaTexts.num(SettleReconcileDashboardSupport.supplierAmountOf(row, col.key())));
        }
        return line;
    }

    private static List<Object> supplierTotalLine(List<SettleSupplierBalanceView> rows,
            List<TextCol> textCols, List<MoneyCol> moneyCols, Set<String> hidden) {
        MoneyData total = SettleReconcileDashboardSupport.supplierTotal(rows, hidden);
        List<Object> line = new ArrayList<>();
        for (TextCol col : textCols) {
            line.add("sup".equals(col.key()) ? TOTAL : null);
        }
        for (MoneyCol col : moneyCols) {
            line.add(total.get(col.key()));
        }
        return line;
    }

    private static SheetData projectSheet(List<RowData> rows, Set<String> hidden) {
        List<MoneyCol> cols = visibleMoneyCols(hidden);
        boolean customerCol = showsCustomer(hidden);
        List<String> headers = projectHeaders(cols, customerCol);
        int moneyStart = 3 + (customerCol ? 1 : 0) + 5;
        List<List<Object>> out = new ArrayList<>();
        for (RowData row : rows) {
            out.add(projectLine(row, cols, customerCol));
        }
        if (!rows.isEmpty()) {
            out.add(projectTotalLine(rows, cols, headers.size(), moneyStart));
        }
        return new SheetData(SHEET_PROJECT, headers, out);
    }

    private static List<String> projectHeaders(List<MoneyCol> cols, boolean customerCol) {
        List<String> headers = new ArrayList<>(List.of("统计月", "项目编号", "项目名称"));
        if (customerCol) {
            headers.add("客户");
        }
        headers.addAll(List.of("行业", "标签", "负责人", "项目经理", "客户结算"));
        cols.forEach(c -> headers.add(c.title()));
        headers.add("核实状态");
        return headers;
    }

    private static List<Object> projectLine(RowData row, List<MoneyCol> cols, boolean customerCol) {
        List<Object> line = new ArrayList<>();
        line.add(row.month());
        line.add(row.proj());
        line.add(row.projectName());
        if (customerCol) {
            line.add(row.customerLabel());
        }
        line.add(row.industry());
        line.add(row.tags());
        line.add(row.owner());
        line.add(row.pm());
        line.add(settlementText(row));
        for (MoneyCol col : cols) {
            line.add(moneyCell(row.customerSettled(), col, row.money()));
        }
        line.add(verifyText(row.needsVerify(), row.pendingVerify()));
        return line;
    }

    private static List<Object> projectTotalLine(List<RowData> rows, List<MoneyCol> cols,
            int size, int moneyStart) {
        List<Object> line = new ArrayList<>(Collections.nCopies(size, null));
        line.set(0, TOTAL);
        MoneyData total = SettleReconcileDashboardSupport.projectTotal(rows);
        for (int i = 0; i < cols.size(); i++) {
            line.set(moneyStart + i, total.get(cols.get(i).key()));
        }
        return line;
    }

    private static Object moneyCell(boolean settled, MoneyCol col, MoneyData money) {
        if (col.settledGated() && !settled) {
            return SettleReconcileConstants.UNSETTLED;
        }
        return money.get(col.key());
    }

    private static String textValue(SettleSupplierBalanceView row, String key) {
        return switch (key) {
            case "sup" -> row.sup();
            case "supplierName" -> row.supplierName();
            default -> row.payer();
        };
    }

    private static String settlementText(RowData row) {
        if (!row.customerSettlementState().isEmpty()) {
            return row.customerSettlementState();
        }
        return row.customerSettled() ? SettleReconcileConstants.SETTLED
                : SettleReconcileConstants.UNSETTLED;
    }

    private static String verifyText(boolean needsVerify, List<String> pending) {
        if (!needsVerify) {
            return SettleReconcileConstants.VERIFIED;
        }
        List<String> labels = pending.stream().map(k -> PENDING_LABELS.getOrDefault(k, k)).toList();
        return labels.isEmpty() ? SettleReconcileConstants.PENDING_VERIFY
                : SettleReconcileConstants.PENDING_VERIFY + "：" + String.join("、", labels);
    }
}
