package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 经营核算状态流转与补录重算验收 (ticket 07):
 * 执行中 → (工作结束) 待核算完成 → 三项确认齐全 核算完成 (允许未收未付);
 * 客户结算更正/供应商结算/费用补录或更正后自动重算已确认收支、最新预估、偏差与结余,
 * 并在业务时间线保留可追溯变更历史; 核算完成不引入月度关账。
 */
@SuppressWarnings("unchecked")
class ProjectAccountingStatusTest extends ProjectForecastTestSupport {

    private static final String PROJECT = "PRJ-FC-ST";
    private static final String NAME = "核算状态项目";

    @BeforeEach
    void seedBase() {
        ledgerProject(9111, PROJECT, NAME, BIZ_NICK);
        insertSup(9101, "状态供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSupItem(9111, 9101, "语音转写", "条", "");
    }

    @Test
    void statusFlowIndependentOfPaymentAndRecomputeOnBackfill() {
        assertOk(setOriginal(PROJECT, "revenue", "1000000", "项目合同总额"));
        assertOk(setOriginal(PROJECT, "expense", "500000", "初始成本测算"));
        assertOk(adjustRemaining(PROJECT, "revenue", "0", "预计已全部确认"));
        assertOk(adjustRemaining(PROJECT, "expense", "0", "预计已全部确认"));
        assertRunningThenAdvanceToPending();
        assertCustomerSettlementRecompute();
        assertSupplierSettlementRecompute();
        assertConfirmCompletedAndCorrection();
        assertExpenseAndReimRecompute();
        assertTimelineReasons();
    }

    private void assertRunningThenAdvanceToPending() {
        assertThat(forecastRow(cookie, PROJECT)).containsEntry("accountingState", "running")
                .containsEntry("accountingStateText", "执行中").containsEntry("workEnded", false);
        // 工作结束: 收入与成本尚未确认 → 待核算完成
        assertOk(post("/api/project/advance", Map.of("id", PROJECT)));
        assertThat(forecastRow(cookie, PROJECT)).containsEntry("workEnded", true)
                .containsEntry("accountingState", "pending")
                .containsEntry("accountingStateText", "待核算完成");
    }

    private void assertCustomerSettlementRecompute() {
        assertOk(savePeriod(bizCookie(), PROJECT, "2026-11", "2026-11-01", "2026-11-30",
                lineOf(100000)));
        assertThat(forecastRow(cookie, PROJECT)).containsEntry("revenueConfirmed", true)
                .containsEntry("revenueConfirmedAmount", "100000.00")
                .containsEntry("revenueLatestAmount", "100000.00")
                .containsEntry("revenueDeviationAmount", "-900000.00")
                .containsEntry("supplierCostConfirmed", false)
                .containsEntry("otherExpenseConfirmed", false)
                .containsEntry("accountingState", "pending");
    }

    private void assertSupplierSettlementRecompute() {
        createAndSettleApply(cookie, PROJECT, "S-9101", "2026-11",
                applyLine("语音转写", 1, 60000, 100, 0));
        assertThat(forecastRow(cookie, PROJECT)).containsEntry("supplierCostConfirmed", true)
                .containsEntry("supplierCostAmount", "60000.00")
                .containsEntry("expenseConfirmedAmount", "60000.00")
                .containsEntry("expenseLatestAmount", "60000.00")
                .containsEntry("expenseDeviationAmount", "-440000.00")
                .containsEntry("expectedBalanceAmount", "40000.00")
                .containsEntry("otherExpenseConfirmed", false)
                .containsEntry("accountingState", "pending");
    }

    private void assertConfirmCompletedAndCorrection() {
        // 确认无其他费用 → 三者齐全, 即使客户未回款/项目未到已收款也核算完成
        assertOk(confirmItem(PROJECT, "other_expense", "本项目无其他费用"));
        assertThat(forecastRow(cookie, PROJECT)).containsEntry("otherExpenseConfirmed", true)
                .containsEntry("expenseConfirmedComplete", true)
                .containsEntry("accountingState", "completed")
                .containsEntry("accountingStateText", "核算完成")
                .containsEntry("confirmedBalanceKnown", true)
                .containsEntry("confirmedBalanceAmount", "40000.00")
                .containsEntry("resultState", "profit");
        // 客户结算更正 → 自动重算
        Map<String, Object> view = monthView(bizCookie(), PROJECT, "2026-11");
        Long periodId = idOf(periodsOf(view).get(0));
        assertOk(savePeriod(bizCookie(), PROJECT, "2026-11", "2026-11-01", "2026-11-30",
                lineOf(80000), periodId, null, "客户复核调减"));
        assertThat(forecastRow(cookie, PROJECT)).containsEntry("revenueConfirmedAmount", "80000.00")
                .containsEntry("revenueLatestAmount", "80000.00")
                .containsEntry("revenueDeviationAmount", "-920000.00")
                .containsEntry("expectedBalanceAmount", "20000.00")
                .containsEntry("confirmedBalanceAmount", "20000.00")
                .containsEntry("accountingState", "completed");
    }

    private void assertExpenseAndReimRecompute() {
        String fin = financeSession("fc_fin_st");
        String expenseId = createExpense(fin, Map.of("kind", "project", "project", PROJECT,
                "attributionMonth", "2026-11", "occurredOn", "2026-11-15", "amount", "5000",
                "category", "设备采购", "remark", "补录设备费"));
        assertThat(forecastRow(cookie, PROJECT)).containsEntry("otherExpenseAmount", "5000.00")
                .containsEntry("expenseConfirmedAmount", "65000.00")
                .containsEntry("expectedBalanceAmount", "15000.00")
                .containsEntry("confirmedBalanceAmount", "15000.00");
        assertOk(postAs(fin, CORRECT, Map.of("id", expenseId, "amount", "4000",
                "reason", "发票金额更正")));
        assertThat(forecastRow(cookie, PROJECT)).containsEntry("otherExpenseAmount", "4000.00")
                .containsEntry("expenseConfirmedAmount", "64000.00")
                .containsEntry("expectedBalanceAmount", "16000.00");
        // 报销终审通过计入其他费用 → 自动重算
        long form = applyReim(PROJECT, NAME, "2026-11-12", "2026-11", "2000");
        approveToEnd(form);
        assertThat(forecastRow(cookie, PROJECT)).containsEntry("otherExpenseAmount", "6000.00")
                .containsEntry("expenseConfirmedAmount", "66000.00")
                .containsEntry("expectedBalanceAmount", "14000.00");
    }

    private void assertTimelineReasons() {
        List<Map<String, Object>> timeline = accountingTimeline(cookie, PROJECT);
        assertThat(timeline).isNotEmpty();
        assertThat(timeline).anySatisfy(r -> {
            assertThat(r).containsEntry("kind", "STATUS_CHANGE");
            Map<String, Object> status = (Map<String, Object>) r.get("status");
            assertThat(status).containsEntry("toStatus", "核算完成");
        });
        assertThat(timeline).extracting(r -> r.get("reason"))
                .contains("客户结算补录或更正", "供应商结算已结算", "费用更正",
                        "报销终审通过计入其他应付");
    }
}
