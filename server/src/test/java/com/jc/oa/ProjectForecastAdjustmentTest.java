package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目全期预估调整与自动计算验收 (ticket 07):
 * 原预计收入 100 万、已确认 60 万、剩余预计 35 万 → 最新 95 万、偏差 -5 万;
 * 原始预估不可覆盖; 剩余预估每次调整保留金额/操作人/时间/依据; 支出侧同理;
 * 全期预估不逐月相加, 也不进入应收应付台账。
 */
@SuppressWarnings("unchecked")
class ProjectForecastAdjustmentTest extends ProjectForecastTestSupport {

    private static final String PROJECT = "PRJ-FC-ADJ";
    private static final String NAME = "预估调整项目";

    @BeforeEach
    void seedBase() {
        oneLineProject(9111, PROJECT, NAME);
        assertOk(savePeriod(cookie, PROJECT, "2026-11", "2026-11-01", "2026-11-30", lineOf(600000)));
        seedSettledSupplierCost(PROJECT, 9111, 9101, "预估供应商甲", "SA-2611-FC", "2026-11",
                "600000");
    }

    @Test
    void originalImmutableRemainingHistoryAndDerivedFigures() {
        String editor = editorSession();
        assertInitialAndOriginal(editor);
        assertRevenueAdjustments(editor);
        assertExpenseAndLedgerAndTimeline(editor);
    }

    private void assertInitialAndOriginal(String editor) {
        Map<String, Object> initial = forecastRow(editor, PROJECT);
        assertThat(initial).containsEntry("accountingState", "running")
                .containsEntry("accountingStateText", "执行中")
                .containsEntry("revenueOriginalKnown", false)
                .containsEntry("revenueConfirmedKnown", true)
                .containsEntry("revenueConfirmedAmount", "600000.00")
                .containsEntry("expenseConfirmedAmount", "600000.00")
                .containsEntry("supplierCostAmount", "600000.00")
                .containsEntry("otherExpenseAmount", "0.00");
        String saved = setOriginal(PROJECT, "revenue", "1000000", "按客户合同预算");
        assertOk(saved);
        assertThat(dataOf(saved)).containsEntry("revenueOriginalKnown", true)
                .containsEntry("revenueOriginalAmount", "1000000.00")
                .containsEntry("revenueOriginalBasis", "按客户合同预算");
        // 原始预估不可覆盖
        String dup = setOriginal(PROJECT, "revenue", "1200000", "企图改写");
        assertThat(code(dup)).isEqualTo("ACC-0002");
        assertThat(forecastRow(editor, PROJECT)).containsEntry("revenueOriginalAmount", "1000000.00")
                .containsEntry("revenueOriginalBasis", "按客户合同预算");
        assertOk(setOriginal(PROJECT, "expense", "800000", "按供应商报价测算"));
        // 未调整剩余预估前, 最新预估未知 (不用零补齐)
        assertThat(forecastRow(editor, PROJECT)).containsEntry("revenueRemainingKnown", false)
                .containsEntry("revenueLatestKnown", false)
                .containsEntry("revenueLatestAmount", null)
                .containsEntry("expenseLatestKnown", false)
                .containsEntry("expectedBalanceKnown", false);
    }

    private void assertRevenueAdjustments(String editor) {
        assertOk(adjustRemaining(PROJECT, "revenue", "350000", "剩余工作量按新排期估算"));
        Map<String, Object> afterRemaining = forecastRow(editor, PROJECT);
        assertThat(afterRemaining).containsEntry("revenueRemainingKnown", true)
                .containsEntry("revenueRemainingAmount", "350000.00")
                .containsEntry("revenueRemainingBasis", "剩余工作量按新排期估算")
                .containsEntry("revenueLatestKnown", true)
                .containsEntry("revenueLatestAmount", "950000.00")
                .containsEntry("revenueDeviationKnown", true)
                .containsEntry("revenueDeviationAmount", "-50000.00");
        List<Map<String, Object>> revHistory =
                (List<Map<String, Object>>) afterRemaining.get("revenueAdjustments");
        assertThat(revHistory).hasSize(1);
        assertThat(revHistory.get(0)).containsEntry("amount", "350000.00")
                .containsEntry("unknown", false).containsEntry("basis", "剩余工作量按新排期估算")
                .containsEntry("operatorName", "预估经办");
        assertOk(adjustRemaining(PROJECT, "revenue", "380000", "客户确认增补范围"));
        Map<String, Object> afterSecond = forecastRow(editor, PROJECT);
        assertThat(afterSecond).containsEntry("revenueRemainingAmount", "380000.00")
                .containsEntry("revenueLatestAmount", "980000.00")
                .containsEntry("revenueDeviationAmount", "-20000.00")
                .containsEntry("revenueOriginalAmount", "1000000.00");
        List<Map<String, Object>> secondHistory =
                (List<Map<String, Object>>) afterSecond.get("revenueAdjustments");
        assertThat(secondHistory).extracting(a -> a.get("amount"))
                .containsExactly("350000.00", "380000.00");
        assertThat(secondHistory).extracting(a -> a.get("basis"))
                .containsExactly("剩余工作量按新排期估算", "客户确认增补范围");
    }

    private void assertExpenseAndLedgerAndTimeline(String editor) {
        assertOk(adjustRemaining(PROJECT, "expense", "150000", "供应商后段成本预计"));
        Map<String, Object> afterExpense = forecastRow(editor, PROJECT);
        assertThat(afterExpense).containsEntry("expenseOriginalAmount", "800000.00")
                .containsEntry("expenseConfirmedAmount", "600000.00")
                .containsEntry("expenseRemainingAmount", "150000.00")
                .containsEntry("expenseLatestAmount", "750000.00")
                .containsEntry("expenseDeviationAmount", "-50000.00")
                .containsEntry("expectedBalanceKnown", true)
                .containsEntry("expectedBalanceAmount", "230000.00");
        // 全期预估不进入应收应付, 也不逐月重复相加
        Map<String, Object> nov = ledgerRow(cookie, "?month=2026-11", PROJECT, "2026-11");
        assertThat(nov).containsEntry("projectReceivable", "600000.00")
                .containsEntry("supplierPayable", "600000.00")
                .containsEntry("otherPayable", "0.00")
                .containsEntry("projectBalance", "0.00");
        assertThat(ledgerRows(cookie, "?month=2026-12&project=" + PROJECT)).isEmpty();
        List<Map<String, Object>> timeline = accountingTimeline(cookie, PROJECT);
        assertThat(timeline).isNotEmpty();
        assertThat(timeline).anySatisfy(r -> assertThat(r).containsEntry("docType", "project_accounting"));
    }

    @Test
    void editorWithoutPointCannotWriteForecast() {
        String pm = baseSession("forecast_pm_deny", PM_NICK, "pm", "[]", 5);
        int status = postStatus(pm, ORIGINAL, Map.of("project", PROJECT, "kind", "revenue",
                "amount", "100", "basis", "无权尝试"));
        assertThat(status).isEqualTo(403);
        Map<String, Object> row = forecastRow(editorSession(), PROJECT);
        assertThat(row).containsEntry("revenueOriginalKnown", false);
    }
}
