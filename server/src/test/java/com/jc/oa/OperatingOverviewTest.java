package com.jc.oa;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 经营总览口径验收 (ticket 08):
 * 11 月命中 10 月及更早开工的存量项目; 发生额按所选期间累计, 全期预估明确标全期且不逐月叠加;
 * 汇总与项目行与项目月度对账台账逐分对上; 无业务发生的月份不纳入项目。
 */
@SuppressWarnings("unchecked")
class OperatingOverviewTest extends OperatingTestSupport {

    private static final String PROJECT = "PRJ-OP-A";
    private static final String NAME = "经营总览项目";

    @BeforeEach
    void seedBase() {
        insertSup(9101, "经营供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProjectAs(9111, PROJECT, NAME, PM_NICK, BIZ_NICK, "1", "[\"长期\"]", "数据标注");
    }

    @Test
    void invoicedAndReceivedFollowBusinessDatesAndBalanceAtPeriodEnd() throws Exception {
        seedTwoMonthsAndForecast();
        Map<String, Object> inv = launchInvoice(cookie, PROJECT, "INV-OP-1", "2026-11-10",
                "2000.00", "1886.79", "113.21", "开票主体甲", "TAX-A");
        confirmPay(cookie, String.valueOf(((Map<?, ?>) inv.get("ar")).get("id")), "2026-11-20");
        Map<String, Object> nov = overviewRow(cookie, "month=2026-11", PROJECT);
        assertThat(metricsOf(nov, "period")).containsEntry("ourInvoiced", "2000.00")
                .containsEntry("customerReceived", "2000.00")
                .containsEntry("customerUnreceived", "1000.00");
        Map<String, Object> ledger = ledgerRows(cookie, "?month=2026-11").get(0);
        assertThat(ledger).containsEntry("ourInvoiced", "2000.00")
                .containsEntry("customerReceived", "2000.00");
        assertThat(metricsOf(summaryOf(cookie, "month=2026-11"), "period"))
                .containsEntry("ourInvoiced", "2000.00").containsEntry("customerReceived", "2000.00");
    }

    @Test
    void monthHitsStockProjectAndForecastIsFullPeriodNotSummed() {
        seedTwoMonthsAndForecast();
        Map<String, Object> nov = overviewRow(cookie, "month=2026-11", PROJECT);
        assertNov(nov);
        Map<String, Object> range = overviewRow(cookie, "from=2026-10&to=2026-11", PROJECT);
        assertRange(range);
        assertSummaryAndLedgerParity(range);
        assertThat(overviewRows(cookie, "month=2026-12")).isEmpty();
    }

    private void seedTwoMonthsAndForecast() {
        assertOk(savePeriod(cookie, PROJECT, "2026-10", "2026-10-01", "2026-10-31", lineOf(1000)));
        assertOk(savePeriod(cookie, PROJECT, "2026-11", "2026-11-01", "2026-11-30", lineOf(2000)));
        seedSettledApply(9301, "SA-2611-OPA", 9101, "经营供应商甲", 9111, "2026-11", "600");
        assertOk(setOriginal(PROJECT, "revenue", "100000", "合同预算"));
        assertOk(setOriginal(PROJECT, "expense", "50000", "成本测算"));
        assertOk(adjustRemaining(PROJECT, "revenue", "35000", "剩余预计收入"));
        assertOk(adjustRemaining(PROJECT, "expense", "15000", "剩余预计成本"));
    }

    private void assertNov(Map<String, Object> row) {
        assertThat(row).containsEntry("proj", PROJECT).containsEntry("projectName", NAME)
                .containsEntry("owner", BIZ_NICK).containsEntry("industry", "数据标注")
                .containsEntry("forecastScope", "full_period").containsEntry("forecastLabel", "项目全期")
                .containsEntry("needsVerify", false);
        assertThat((List<String>) row.get("businessMonths")).containsExactly("2026-11");
        Map<String, Object> metrics = metricsOf(row, "period");
        assertThat(metrics).containsEntry("customerSettled", true)
                .containsEntry("projectReceivable", "2000.00")
                .containsEntry("ourInvoiced", "0.00").containsEntry("customerReceived", "0.00")
                .containsEntry("supplierPayable", "600.00").containsEntry("pendingTotal", "0.00")
                .containsEntry("supplierPaid", "0.00").containsEntry("otherPayable", "0.00")
                .containsEntry("projectPayable", "600.00").containsEntry("dualDiff", "1400.00")
                .containsEntry("projectBalance", "1400.00").containsEntry("projectUnsettled", "600.00");
        Map<String, Object> forecast = forecastOf(row);
        assertThat(forecast).containsEntry("scope", "full_period").containsEntry("label", "项目全期")
                .containsEntry("revenueConfirmedAmount", "3000.00")
                .containsEntry("revenueLatestAmount", "38000.00")
                .containsEntry("revenueDeviationAmount", "-62000.00")
                .containsEntry("expenseConfirmedAmount", "600.00")
                .containsEntry("expenseLatestAmount", "15600.00")
                .containsEntry("expenseDeviationAmount", "-34400.00")
                .containsEntry("expectedBalanceAmount", "22400.00");
    }

    private void assertRange(Map<String, Object> row) {
        assertThat((List<String>) row.get("businessMonths"))
                .containsExactly("2026-10", "2026-11");
        Map<String, Object> metrics = metricsOf(row, "period");
        assertThat(metrics).containsEntry("projectReceivable", "3000.00")
                .containsEntry("supplierPayable", "600.00")
                .containsEntry("dualDiff", "2400.00").containsEntry("projectBalance", "2400.00")
                .containsEntry("projectUnsettled", "600.00");
        Map<String, Object> forecast = forecastOf(row);
        assertThat(forecast).containsEntry("revenueLatestAmount", "38000.00")
                .containsEntry("expenseLatestAmount", "15600.00")
                .containsEntry("expectedBalanceAmount", "22400.00");
    }

    private void assertSummaryAndLedgerParity(Map<String, Object> row) {
        Map<String, Object> sum = summaryOf(cookie, "from=2026-10&to=2026-11");
        assertThat(sum).containsEntry("periodType", "custom")
                .containsEntry("from", "2026-10").containsEntry("to", "2026-11")
                .containsEntry("fullPeriod", false).containsEntry("projectCount", 1)
                .containsEntry("forecastScope", "full_period").containsEntry("forecastLabel", "项目全期");
        Map<String, Object> sumMetrics = metricsOf(sum, "period");
        assertThat(sumMetrics).containsEntry("projectReceivable", "3000.00")
                .containsEntry("supplierPayable", "600.00").containsEntry("dualDiff", "2400.00")
                .containsEntry("projectBalance", "2400.00");
        Map<String, Object> sumForecast = forecastOf(sum);
        assertThat(sumForecast).containsEntry("scope", "full_period")
                .containsEntry("revenueLatestAmount", "38000.00")
                .containsEntry("expenseLatestAmount", "15600.00");
        Map<String, Object> novSum = summaryOf(cookie, "month=2026-11");
        assertThat(metricsOf(novSum, "period")).containsEntry("projectReceivable", "2000.00");
        assertThat(forecastOf(novSum)).containsEntry("revenueLatestAmount", "38000.00");

        List<Map<String, Object>> ledger = ledgerRows(cookie, "?from=2026-10&to=2026-11");
        Map<String, Object> rowMetrics = metricsOf(row, "period");
        for (String field : List.of("projectReceivable", "ourInvoiced", "customerReceived",
                "supplierPayable", "pendingTotal", "supplierPaid", "otherPayable",
                "projectPayable", "dualDiff", "projectBalance")) {
            BigDecimal expected = BigDecimal.ZERO;
            for (Map<String, Object> lr : ledger) {
                Object v = lr.get(field);
                if (v != null) {
                    expected = expected.add(new BigDecimal(String.valueOf(v)));
                }
            }
            assertThat(new BigDecimal(String.valueOf(rowMetrics.get(field))))
                    .as("台账对账 " + field).isEqualByComparingTo(expected);
        }
        assertThat(rowMetrics.get("projectUnsettled"))
                .isEqualTo(ledgerRows(cookie, "?month=2026-11").get(0).get("projectUnsettled"));
    }
}
