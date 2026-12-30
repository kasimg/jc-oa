package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.dto.ReconcileLedgerRowView;
import com.jc.oa.settle.dto.SettleSupplierBalanceView;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 对账看板汇总纯规则 (reconcile ticket 09):
 * 与 Web biz/reconcile 同口径 —— 发生额跨月累加, 项目未付清余额取期末; 隐藏字段先兜成空, 再算汇总;
 * 客户汇总只吃客户维度字段, 供应商实际未付余额及三组成仅供应商维度求和, 不混入项目未结算.
 */
final class SettleReconcileDashboardSupport {

    static final String BALANCE_KEY = "projectUnsettled";
    static final List<String> FLOW_KEYS = List.of("projectReceivable", "ourInvoiced",
            "customerReceived", "supplierPayable", "pendingTotal", "supplierPaid",
            "customerSettleMinusPaid", "receivedMinusPaid", "dualDiff", "otherPayable",
            "projectPayable", "internalBaseCost", "projectBalance");
    static final List<String> SUPPLIER_KEYS = List.of("settledTotal", "paidInPeriod",
            "billUnpaidBalance", "unbilledSettled", "formedUnpaid", "partialRemaining",
            "actualUnpaidBalance");

    /** 字段键→金额的展示口径容器 (不透出 Map, 避免 service 层 Map 出参 ArchUnit 违规) */
    static final class MoneyData {
        private final Map<String, BigDecimal> values = new LinkedHashMap<>();

        void put(String key, BigDecimal value) {
            values.put(key, value);
        }

        BigDecimal get(String key) {
            return values.get(key);
        }

        boolean containsKey(String key) {
            return values.containsKey(key);
        }
    }

    private SettleReconcileDashboardSupport() {
    }

    /** 台账行脱敏后的看板数据 (hidden 字段在进入汇总前已剔除) */
    record RowData(String month, String proj, String projectName, String customer,
            String customerName, String customerShort, String customerLabel, String industry,
            String tags, String owner, String pm, boolean customerSettled,
            String customerSettlementState, boolean needsVerify, List<String> pendingVerify,
            MoneyData money) {
    }

    record TrendData(String month, boolean customerSettled, MoneyData money) {
    }

    record CustomerData(String key, String customer, String customerName, String customerShort,
            String label, int projectCount, boolean customerSettled,
            String customerSettlementState, boolean needsVerify, MoneyData money) {
    }

    static RowData rowOf(ReconcileLedgerRowView row, Set<String> hidden) {
        String customerName = hidden.contains("customerName") ? EMPTY : OaTexts.text(row.customerName());
        String customerShort = hidden.contains("customerShort") ? EMPTY : OaTexts.text(row.customerShort());
        String customer = OaTexts.text(row.customer());
        String label = firstNonEmpty(customerName, customerShort, customer);
        MoneyData money = new MoneyData();
        List<String> allKeys = new ArrayList<>(FLOW_KEYS);
        allKeys.add(BALANCE_KEY);
        for (String key : allKeys) {
            BigDecimal value = hidden.contains(key) ? null : amountOf(row, key);
            if (value != null) {
                money.put(key, value);
            }
        }
        return new RowData(OaTexts.text(row.month()), OaTexts.text(row.proj()),
                OaTexts.text(row.projectName()), customer, customerName, customerShort, label,
                OaTexts.text(row.industry()), String.join("、",
                        row.tags() == null ? List.of() : row.tags()),
                OaTexts.text(row.owner()), OaTexts.text(row.pm()), row.customerSettled(),
                OaTexts.text(row.customerSettlementState()), row.needsVerify(),
                row.pendingVerify() == null ? List.of() : row.pendingVerify(), money);
    }

    private static BigDecimal amountOf(ReconcileLedgerRowView row, String key) {
        String value = switch (key) {
            case "projectReceivable" -> row.projectReceivable();
            case "ourInvoiced" -> row.ourInvoiced();
            case "customerReceived" -> row.customerReceived();
            case "customerSettleMinusPaid" -> row.customerSettleMinusPaid();
            case "receivedMinusPaid" -> row.receivedMinusPaid();
            case "dualDiff" -> row.dualDiff();
            case "projectBalance" -> row.projectBalance();
            default -> executionAmountOf(row, key);
        };
        return OaTexts.num(value);
    }

    private static String executionAmountOf(ReconcileLedgerRowView row, String key) {
        return switch (key) {
            case "supplierPayable" -> row.supplierPayable();
            case "pendingTotal" -> row.pendingTotal();
            case "supplierPaid" -> row.supplierPaid();
            case "otherPayable" -> row.otherPayable();
            case "projectPayable" -> row.projectPayable();
            case "internalBaseCost" -> row.internalBaseCost();
            default -> row.projectUnsettled();
        };
    }

    static List<TrendData> trend(List<RowData> rows) {
        Set<String> months = new LinkedHashSet<>();
        for (RowData row : rows) {
            if (!row.month().isEmpty()) {
                months.add(row.month());
            }
        }
        List<String> sorted = new ArrayList<>(months);
        sorted.sort(Comparator.naturalOrder());
        List<TrendData> out = new ArrayList<>();
        for (String month : sorted) {
            List<RowData> monthRows = rows.stream().filter(r -> month.equals(r.month())).toList();
            MoneyData money = sumFlows(monthRows);
            putBalance(money, balanceAtMonth(rows, month));
            out.add(new TrendData(month,
                    monthRows.stream().anyMatch(RowData::customerSettled), money));
        }
        return out;
    }

    static MoneyData trendTotal(List<RowData> rows) {
        MoneyData money = sumFlows(rows);
        putBalance(money, balanceAtMonth(rows, null));
        return money;
    }

    static List<CustomerData> customers(List<RowData> rows) {
        Map<String, List<RowData>> groups = new LinkedHashMap<>();
        for (RowData row : rows) {
            String key = row.customer().isEmpty() ? row.customerLabel() : row.customer();
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
        }
        List<CustomerData> out = new ArrayList<>();
        for (Map.Entry<String, List<RowData>> entry : groups.entrySet()) {
            out.add(customerRow(entry.getKey(), entry.getValue()));
        }
        out.sort(Comparator.comparing(CustomerData::label).thenComparing(CustomerData::key));
        return out;
    }

    private static CustomerData customerRow(String key, List<RowData> group) {
        RowData first = group.get(0);
        boolean settled = group.stream().anyMatch(RowData::customerSettled);
        MoneyData money = sumFlows(group);
        putBalance(money, balanceAtMonth(group, null));
        Set<String> projects = new LinkedHashSet<>();
        for (RowData row : group) {
            projects.add(row.proj());
        }
        return new CustomerData(key, first.customer(), first.customerName(),
                first.customerShort(), first.customerLabel(), projects.size(), settled,
                settled ? "已结算" : "未结算",
                group.stream().anyMatch(RowData::needsVerify), money);
    }

    static MoneyData customerTotal(List<RowData> rows) {
        MoneyData money = sumFlows(rows);
        putBalance(money, balanceAtMonth(rows, null));
        return money;
    }

    static MoneyData projectTotal(List<RowData> rows) {
        MoneyData money = sumFlows(rows);
        putBalance(money, balanceAtMonth(rows, null));
        return money;
    }

    static MoneyData supplierTotal(List<SettleSupplierBalanceView> rows,
            Set<String> hidden) {
        MoneyData out = new MoneyData();
        for (String key : SUPPLIER_KEYS) {
            if (hidden.contains(key)) {
                continue;
            }
            BigDecimal sum = null;
            for (SettleSupplierBalanceView row : rows) {
                BigDecimal value = OaTexts.num(supplierAmountOf(row, key));
                if (value != null) {
                    sum = sum == null ? value : sum.add(value);
                }
            }
            if (sum != null) {
                out.put(key, sum);
            }
        }
        return out;
    }

    static String supplierAmountOf(SettleSupplierBalanceView row, String key) {
        return switch (key) {
            case "settledTotal" -> row.settledTotal();
            case "paidInPeriod" -> row.paidInPeriod();
            case "billUnpaidBalance" -> row.billUnpaidBalance();
            case "unbilledSettled" -> row.unbilledSettled();
            case "formedUnpaid" -> row.formedUnpaid();
            case "partialRemaining" -> row.partialRemaining();
            default -> row.actualUnpaidBalance();
        };
    }

    private static MoneyData sumFlows(List<RowData> rows) {
        MoneyData out = new MoneyData();
        for (String key : FLOW_KEYS) {
            BigDecimal sum = null;
            for (RowData row : rows) {
                BigDecimal value = row.money().get(key);
                if (value != null) {
                    sum = sum == null ? value : sum.add(value);
                }
            }
            if (sum != null) {
                out.put(key, sum);
            }
        }
        return out;
    }

    /** 截至 month 月末余额: 各项目取 ≤month 最近一期行余额求和; month 为空取期末 */
    private static BigDecimal balanceAtMonth(List<RowData> rows, String month) {
        Map<String, RowData> latest = new LinkedHashMap<>();
        for (RowData row : rows) {
            if (month != null && row.month().compareTo(month) > 0) {
                continue;
            }
            RowData prev = latest.get(row.proj());
            if (prev == null || row.month().compareTo(prev.month()) >= 0) {
                latest.put(row.proj(), row);
            }
        }
        BigDecimal sum = null;
        for (RowData row : latest.values()) {
            BigDecimal value = row.money().get(BALANCE_KEY);
            if (value != null) {
                sum = sum == null ? value : sum.add(value);
            }
        }
        return sum;
    }

    private static void putBalance(MoneyData money, BigDecimal value) {
        if (value != null) {
            money.put(BALANCE_KEY, value);
        }
    }

    private static String firstNonEmpty(String... values) {
        for (String value : values) {
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return EMPTY;
    }
}
