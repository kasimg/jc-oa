package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 预估未知/真实零元/未结算不误判亏损与跨月缺口验收 (ticket 07):
 * 计算依据缺失明确标为未知不用零补齐; 无客户结算且供应商应付 3 万时只展示已知成本与结算缺口,
 * 不判作确定亏损; 已确认零元结算为有效金额; 跨月已知部分金额不能掩盖其他期间结算缺口。
 */
@SuppressWarnings("unchecked")
class ProjectAccountingMissingSettlementTest extends ProjectForecastTestSupport {

    private static final String PROJECT = "PRJ-FC-MISS";
    private static final String NAME = "未结算项目";

    @BeforeEach
    void seedBase() {
        oneLineProject(9111, PROJECT, NAME);
        seedSettledSupplierCost(PROJECT, 9111, 9101, "缺口供应商", "SA-2611-MISS", "2026-11",
                "30000");
    }

    @Test
    void noSettlementShowsKnownCostAndGapInsteadOfDefiniteLoss() {
        Map<String, Object> row = forecastRow(cookie, PROJECT);
        assertThat(row).containsEntry("customerSettled", false)
                .containsEntry("revenueConfirmedKnown", false)
                .containsEntry("revenueConfirmedAmount", null)
                .containsEntry("supplierCostAmount", "30000.00")
                .containsEntry("expenseConfirmedAmount", "30000.00")
                .containsEntry("settlementMissing", true)
                .containsEntry("resultState", "settlement_missing")
                .containsEntry("resultStateText", "结算缺失")
                .containsEntry("confirmedBalanceKnown", false)
                .containsEntry("confirmedBalanceAmount", null)
                .containsEntry("expectedBalanceKnown", false);
        assertThat((List<String>) row.get("missingSettlementMonths")).containsExactly("2026-11");
        assertThat(String.valueOf(row.get("resultState"))).isNotEqualTo("loss");

        // 未知预估明确标 unknown, 不用 0.00 补齐
        assertOk(setOriginalUnknown(PROJECT, "expense", "供应商未给完整报价"));
        assertOk(adjustRemainingUnknown(PROJECT, "expense", "后段工作量依据缺失"));
        Map<String, Object> unknown = forecastRow(cookie, PROJECT);
        assertThat(unknown).containsEntry("expenseOriginalKnown", false)
                .containsEntry("expenseOriginalAmount", null)
                .containsEntry("expenseOriginalBasis", "供应商未给完整报价")
                .containsEntry("expenseRemainingKnown", false)
                .containsEntry("expenseRemainingAmount", null)
                .containsEntry("expenseLatestKnown", false)
                .containsEntry("expenseLatestAmount", null)
                .containsEntry("expenseDeviationKnown", false)
                .containsEntry("expenseDeviationAmount", null);
    }

    @Test
    void confirmedZeroSettlementIsValidAmountAndPartialMonthsDoNotHideGap() {
        // 已确认零元结算 + 确认无其他费用: 有效零元, 已知成本下可判确定结果
        assertOk(savePeriod(cookie, PROJECT, "2026-11", "2026-11-01", "2026-11-30", lineOf(0)));
        assertOk(confirmItem(PROJECT, "other_expense", "本项目无其他费用"));
        Map<String, Object> zero = forecastRow(cookie, PROJECT);
        assertThat(zero).containsEntry("customerSettled", true)
                .containsEntry("revenueConfirmedKnown", true)
                .containsEntry("revenueConfirmedAmount", "0.00")
                .containsEntry("settlementMissing", false)
                .containsEntry("expenseConfirmedComplete", true)
                .containsEntry("confirmedBalanceKnown", true)
                .containsEntry("confirmedBalanceAmount", "-30000.00")
                .containsEntry("resultState", "loss");

        // 跨月已知部分金额不能掩盖其他期间缺口: 12 月另有成本 20000, 客户只结算 11 月 30000
        fixtureProject(9112, "PRJ-FC-GAP", "跨月缺口项目");
        insertCustomerCombo(9112, "内容审核", "条", "标注", "1", "Q-01", "");
        insertApply(9351, "SA-2611-GAP1", 9101, "缺口供应商", 9112, "2026-11", 5, 1,
                "镇江嘉创", 3, "30000");
        insertLine(9351, "语音转写", "条", "1", "30000", "30000", "0");
        insertApply(9352, "SA-2612-GAP2", 9101, "缺口供应商", 9112, "2026-12", 5, 1,
                "镇江嘉创", 3, "20000");
        insertLine(9352, "语音转写", "条", "1", "20000", "20000", "0");
        assertOk(savePeriod(cookie, "PRJ-FC-GAP", "2026-11", "2026-11-01", "2026-11-30",
                lineOf(30000)));
        Map<String, Object> gap = forecastRow(cookie, "PRJ-FC-GAP");
        assertThat(gap).containsEntry("customerSettled", true)
                .containsEntry("revenueConfirmedAmount", "30000.00")
                .containsEntry("supplierCostAmount", "50000.00")
                .containsEntry("settlementMissing", true)
                .containsEntry("resultState", "settlement_missing")
                .containsEntry("confirmedBalanceKnown", false)
                .containsEntry("confirmedBalanceAmount", null);
        assertThat((List<String>) gap.get("missingSettlementMonths")).containsExactly("2026-12");
    }
}
