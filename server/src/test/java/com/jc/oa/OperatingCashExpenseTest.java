package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 跨月费用/实际收付/待归属与公司公共费用独立列示验收 (ticket 08):
 * 11 月应收 100 万、供应商应付 60 万; 11 月差旅 5 万、12 月终审、次年 1 月实付 →
 * 终审后 11 月双侧差额 40 万、项目结余 35 万, 1 月现金仅扣 5 万;
 * 财务直接费用按 paidOn/paidAmount 计现金, 待归属费用与公司公共费用独立列示不进入项目成本.
 */
@SuppressWarnings("unchecked")
class OperatingCashExpenseTest extends OperatingTestSupport {

    private static final String PROJECT = "PRJ-OP-CASH";
    private static final String NAME = "现金费用项目";

    @BeforeEach
    void seedBase() {
        insertSup(9101, "现金供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProjectAs(9111, PROJECT, NAME, PM_NICK, BIZ_NICK, "1", null, null);
        assertOk(savePeriod(cookie, PROJECT, "2026-11", "2026-11-01", "2026-11-30",
                lineOf(1000000)));
        seedSettledApply(9301, "SA-2611-OPC", 9101, "现金供应商甲", 9111, "2026-11", "600000");
    }

    @Test
    void crossMonthReimApprovedThenPaidIsCostAtAttributionAndCashAtPayDate() {
        long form = applyReim(PROJECT, NAME, "2026-11-12", "2026-11", "50000");
        OaTime.pinForTest(LocalDateTime.of(2026, 12, 18, 10, 0));
        try {
            approveToEnd(form);
        } finally {
            OaTime.pinForTest(null);
        }
        Map<String, Object> nov = overviewRow(cookie, "month=2026-11", PROJECT);
        assertThat(metricsOf(nov, "period")).containsEntry("projectReceivable", "1000000.00")
                .containsEntry("supplierPayable", "600000.00").containsEntry("otherPayable", "50000.00")
                .containsEntry("dualDiff", "400000.00").containsEntry("projectBalance", "350000.00")
                .containsEntry("reimCashPaid", "0.00");
        Map<String, Object> novSum = summaryOf(cookie, "month=2026-11");
        assertThat(metricsOf(novSum, "period")).containsEntry("projectBalance", "350000.00");
        assertThat(ledgerRow(cookie, "?month=2026-11", PROJECT, "2026-11"))
                .containsEntry("otherPayable", "50000.00").containsEntry("projectBalance", "350000.00");

        String code = String.valueOf(reimRow(form).get("id"));
        OaTime.pinForTest(LocalDateTime.of(2027, 1, 10, 10, 0));
        try {
            assertOk(post(MARK_PAID_PATH, Map.of("ids", List.of(code))));
        } finally {
            OaTime.pinForTest(null);
        }
        Map<String, Object> jan = overviewRow(cookie, "month=2027-01", PROJECT);
        assertThat((List<String>) jan.get("businessMonths")).containsExactly("2027-01");
        assertThat(metricsOf(jan, "period")).containsEntry("reimCashPaid", "50000.00")
                .containsEntry("expenseCashPaid", "0.00");
        assertThat(metricsOf(summaryOf(cookie, "month=2027-01"), "period"))
                .containsEntry("reimCashPaid", "50000.00");
        // 1 月不改归属月成本; 台账 1 月无成本行
        assertThat(ledgerRows(cookie, "?month=2027-01")).isEmpty();
    }

    @Test
    void directExpenseCashAndPendingPublicListedIndependently() {
        String fin = financeSession("op_exp_fin");
        createExpense(fin, Map.of("kind", "project", "project", PROJECT,
                "attributionMonth", "2026-11", "occurredOn", "2026-11-15", "amount", "8000",
                "category", "设备采购", "remark", "项目直接费用", "paidOn", "2026-12-10",
                "paidAmount", "8000"));
        createExpense(fin, Map.of("kind", "pending", "attributionMonth", "2026-11",
                "occurredOn", "2026-11-16", "amount", "3000", "remark", "待归属押金",
                "paidOn", "2026-12-11", "paidAmount", "3000"));
        createExpense(fin, Map.of("kind", "public", "attributionMonth", "2026-11",
                "occurredOn", "2026-11-17", "amount", "2000", "category", "行政办公",
                "remark", "总部办公用品", "paidOn", "2026-12-12", "paidAmount", "2000"));

        Map<String, Object> nov = overviewRow(cookie, "month=2026-11", PROJECT);
        assertThat(metricsOf(nov, "period")).containsEntry("otherPayable", "8000.00")
                .containsEntry("projectBalance", "392000.00").containsEntry("expenseCashPaid", "0.00");
        Map<String, Object> novSum = summaryOf(cookie, "month=2026-11");
        assertThat(novSum).containsEntry("pendingExpenseAmount", "3000.00")
                .containsEntry("pendingExpenseCount", 1).containsEntry("pendingExpenseCashPaid", "0.00")
                .containsEntry("publicExpenseAmount", "2000.00").containsEntry("publicExpenseCount", 1)
                .containsEntry("publicExpenseCashPaid", "0.00");
        assertPendingPublicRows("month=2026-11", "3000.00", "2000.00", "0.00", "0.00");

        Map<String, Object> dec = overviewRow(cookie, "month=2026-12", PROJECT);
        assertThat(metricsOf(dec, "period")).containsEntry("expenseCashPaid", "8000.00")
                .containsEntry("reimCashPaid", "0.00");
        Map<String, Object> decSum = summaryOf(cookie, "month=2026-12");
        assertThat(decSum).containsEntry("pendingExpenseAmount", "0.00")
                .containsEntry("pendingExpenseCashPaid", "3000.00")
                .containsEntry("publicExpenseAmount", "0.00")
                .containsEntry("publicExpenseCashPaid", "2000.00");
        assertPendingPublicRows("month=2026-12", "0.00", "0.00", "3000.00", "2000.00");
    }

    private void assertPendingPublicRows(String query, String pendingAmount, String publicAmount,
            String pendingCash, String publicCash) {
        for (String view : List.of("fundingGap", "costComposition")) {
            List<Map<String, Object>> rows = analysisRows(cookie, "view=" + view + "&" + query);
            Map<String, Object> pending = rows.stream()
                    .filter(r -> "expense".equals(r.get("dimension")) && "pending".equals(r.get("dimKey")))
                    .findFirst().orElseThrow();
            Map<String, Object> pub = rows.stream()
                    .filter(r -> "expense".equals(r.get("dimension")) && "public".equals(r.get("dimKey")))
                    .findFirst().orElseThrow();
            assertThat(pending).containsEntry("dimLabel", "待归属费用");
            assertThat(pub).containsEntry("dimLabel", "公司公共费用");
            Map<String, Object> pm = metricsOf(pending, "current");
            Map<String, Object> pu = metricsOf(pub, "current");
            assertThat(pm).containsEntry("expenseAmount", pendingAmount)
                    .containsEntry("expenseCashPaid", pendingCash);
            assertThat(pu).containsEntry("expenseAmount", publicAmount)
                    .containsEntry("expenseCashPaid", publicCash);
        }
    }
}
