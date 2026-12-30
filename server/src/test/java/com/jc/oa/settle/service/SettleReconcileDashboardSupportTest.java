package com.jc.oa.settle.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.settle.dto.ReconcileLedgerRowView;
import com.jc.oa.settle.dto.SettleSupplierBalanceView;
import com.jc.oa.settle.service.SettleReconcileDashboardSupport.MoneyData;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 对账看板汇总纯规则单测 (reconcile ticket 09):
 * 跨月发生额累加、项目/客户余额取期末值 (不逐月相加); 供应商实际未付余额及三组成只在供应商维度;
 * 隐藏字段不参与汇总, 客户名回落可见简称.
 */
class SettleReconcileDashboardSupportTest {

    private static ReconcileLedgerRowView row(String month, String proj, String customer,
            String customerName, String customerShort, boolean settled, String receivable,
            String paid, String unsettled) {
        String c = settled ? receivable : null;
        return new ReconcileLedgerRowView(month, proj, proj + "项目", customer, customerName,
                customerShort, "数据标注", List.of("长期"), "商务甲", List.of("商务甲"), "PM甲",
                "SNAPSHOT", false, List.of(), settled, settled ? "已结算" : "未结算",
                c, "0.00", "0.00", "0.00", "0.00", paid, c, "0.00", c, "0.00",
                "0.00", "0.00", c, unsettled);
    }

    private static List<ReconcileLedgerRowView> sampleRows() {
        return List.of(
                row("2026-11", "PRJ-A", "C1", "客户全称", "客户简称", true, "100.00", "0.00", "80.00"),
                row("2026-11", "PRJ-B", "C2", "客户乙", "乙简称", true, "60.00", "0.00", "40.00"),
                row("2026-12", "PRJ-A", "C1", "客户全称", "客户简称", false, "0.00", "80.00", "0.00"),
                row("2026-12", "PRJ-B", "C2", "客户乙", "乙简称", false, "0.00", "40.00", "0.00"));
    }

    @Test
    @DisplayName("月度趋势: 跨月发生额按月累加; 月末余额项目结转; 合计余额取期末 0 而非 11 月 120 相加")
    void trendFlowsAccumulateBalancesPeriodEnd() {
        List<SettleReconcileDashboardSupport.RowData> rows =
                sampleRows().stream().map(r -> SettleReconcileDashboardSupport.rowOf(r, Set.of())).toList();
        List<SettleReconcileDashboardSupport.TrendData> trend =
                SettleReconcileDashboardSupport.trend(rows);
        assertThat(trend).extracting(SettleReconcileDashboardSupport.TrendData::month)
                .containsExactly("2026-11", "2026-12");
        MoneyData nov = trend.get(0).money();
        assertThat(nov.get("projectReceivable")).isEqualByComparingTo("160");
        assertThat(nov.get("supplierPaid")).isEqualByComparingTo("0");
        assertThat(nov.get("projectUnsettled")).isEqualByComparingTo("120");
        assertThat(trend.get(0).customerSettled()).isTrue();
        MoneyData dec = trend.get(1).money();
        assertThat(dec.containsKey("projectReceivable")).isFalse();
        assertThat(dec.get("supplierPaid")).isEqualByComparingTo("120");
        assertThat(dec.get("projectUnsettled")).isEqualByComparingTo("0");
        assertThat(trend.get(1).customerSettled()).isFalse();

        MoneyData total = SettleReconcileDashboardSupport.trendTotal(rows);
        assertThat(total.get("projectReceivable")).isEqualByComparingTo("160");
        assertThat(total.get("supplierPaid")).isEqualByComparingTo("120");
        assertThat(total.get("projectUnsettled")).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("项目/客户合计: 发生额累加, 项目未付清取各项目期末; 客户汇总按可见名称排序与隐藏列")
    void customerAndProjectTotalsAndMasking() {
        List<SettleReconcileDashboardSupport.RowData> rows =
                sampleRows().stream().map(r -> SettleReconcileDashboardSupport.rowOf(r, Set.of())).toList();
        List<SettleReconcileDashboardSupport.CustomerData> customers =
                SettleReconcileDashboardSupport.customers(rows);
        assertThat(customers).extracting(SettleReconcileDashboardSupport.CustomerData::key)
                .containsExactly("C2", "C1");
        SettleReconcileDashboardSupport.CustomerData c1 = customers.stream()
                .filter(c -> "C1".equals(c.key())).findFirst().orElseThrow();
        assertThat(c1.label()).isEqualTo("客户全称");
        assertThat(c1.projectCount()).isEqualTo(1);
        assertThat(c1.money().get("supplierPaid")).isEqualByComparingTo("80");
        assertThat(c1.money().get("projectUnsettled")).isEqualByComparingTo("0");

        MoneyData cTotal = SettleReconcileDashboardSupport.customerTotal(rows);
        assertThat(cTotal.get("projectReceivable")).isEqualByComparingTo("160");
        assertThat(cTotal.get("projectUnsettled")).isEqualByComparingTo("0");
        MoneyData pTotal = SettleReconcileDashboardSupport.projectTotal(rows);
        assertThat(pTotal.get("supplierPaid")).isEqualByComparingTo("120");
        assertThat(pTotal.get("projectUnsettled")).isEqualByComparingTo("0");

        Set<String> hidden = Set.of("customerName", "projectReceivable", "ourInvoiced",
                "customerReceived", "customerSettleMinusPaid", "receivedMinusPaid", "dualDiff",
                "projectBalance");
        List<SettleReconcileDashboardSupport.RowData> masked =
                sampleRows().stream().map(r -> SettleReconcileDashboardSupport.rowOf(r, hidden)).toList();
        SettleReconcileDashboardSupport.CustomerData maskedC1 =
                SettleReconcileDashboardSupport.customers(masked).stream()
                        .filter(c -> "C1".equals(c.key())).findFirst().orElseThrow();
        assertThat(maskedC1.label()).isEqualTo("客户简称");
        for (String key : List.of("projectReceivable", "ourInvoiced", "customerReceived",
                "dualDiff", "projectBalance")) {
            assertThat(maskedC1.money().containsKey(key)).isFalse();
        }
        assertThat(maskedC1.money().get("supplierPaid")).isEqualByComparingTo("80");
        MoneyData maskedTotal = SettleReconcileDashboardSupport.projectTotal(masked);
        assertThat(maskedTotal.containsKey("projectReceivable")).isFalse();
        assertThat(maskedTotal.containsKey("ourInvoiced")).isFalse();
        assertThat(maskedTotal.get("supplierPaid")).isEqualByComparingTo("120");
    }

    @Test
    @DisplayName("供应商合计: 实际未付余额与三组成按供应商行求和, 隐藏列不进合计")
    void supplierTotalSumsComposition() {
        List<SettleSupplierBalanceView> sups = List.of(
                new SettleSupplierBalanceView("S-9101", "供应商甲", "镇江嘉创", "2026-11", "2026-12",
                        "180.00", "40.00", "110.00", "30.00", "50.00", "60.00", "140.00",
                        List.of(), List.of()),
                new SettleSupplierBalanceView("S-9102", "供应商乙", "镇江嘉创", "2026-11", "2026-12",
                        "20.00", "0.00", "0.00", "20.00", "0.00", "0.00", "20.00",
                        List.of(), List.of()));
        MoneyData total = SettleReconcileDashboardSupport.supplierTotal(sups, Set.of());
        assertThat(total.get("actualUnpaidBalance")).isEqualByComparingTo("160");
        assertThat(total.get("unbilledSettled")).isEqualByComparingTo("50");
        assertThat(total.get("formedUnpaid")).isEqualByComparingTo("50");
        assertThat(total.get("partialRemaining")).isEqualByComparingTo("60");
        assertThat(total.get("settledTotal")).isEqualByComparingTo("200");

        MoneyData masked = SettleReconcileDashboardSupport.supplierTotal(sups,
                Set.of("actualUnpaidBalance", "unbilledSettled"));
        assertThat(masked.containsKey("actualUnpaidBalance")).isFalse();
        assertThat(masked.containsKey("unbilledSettled")).isFalse();
        assertThat(masked.get("formedUnpaid")).isEqualByComparingTo("50");
    }
}
