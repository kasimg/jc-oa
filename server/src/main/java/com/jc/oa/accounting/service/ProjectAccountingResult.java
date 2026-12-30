package com.jc.oa.accounting.service;

import java.util.List;

/**
 * 项目经营核算计算结果 (只读装配与重算快照共用): 收入/支出预估与确认全额、偏差、结余、
 * 结算缺失月份与经营核算状态; 金额为十进制字符串或 null (未知/缺失, 不用零补齐)。
 */
public record ProjectAccountingResult(Long projectId, String project, String projectName,
        Integer projectStatus, boolean workEnded,
        String accountingState, String accountingStateText,
        boolean customerSettled, boolean settlementMissing, List<String> missingSettlementMonths,
        boolean revenueConfirmed, boolean supplierCostConfirmed, boolean otherExpenseConfirmed,
        boolean expenseConfirmedComplete,
        boolean revenueOriginalKnown, String revenueOriginalAmount, String revenueOriginalBasis,
        String revenueOriginalBy, String revenueOriginalAt,
        boolean revenueConfirmedKnown, String revenueConfirmedAmount,
        boolean revenueRemainingKnown, String revenueRemainingAmount, String revenueRemainingBasis,
        String revenueRemainingBy, String revenueRemainingAt,
        boolean revenueLatestKnown, String revenueLatestAmount,
        boolean revenueDeviationKnown, String revenueDeviationAmount,
        List<AdjustmentRow> revenueAdjustments,
        boolean expenseOriginalKnown, String expenseOriginalAmount, String expenseOriginalBasis,
        String expenseOriginalBy, String expenseOriginalAt,
        String expenseConfirmedAmount, String supplierCostAmount, String otherExpenseAmount,
        String internalBaseCostAmount,
        boolean expenseRemainingKnown, String expenseRemainingAmount, String expenseRemainingBasis,
        String expenseRemainingBy, String expenseRemainingAt,
        boolean expenseLatestKnown, String expenseLatestAmount,
        boolean expenseDeviationKnown, String expenseDeviationAmount,
        List<AdjustmentRow> expenseAdjustments,
        String resultState, String resultStateText,
        boolean expectedBalanceKnown, String expectedBalanceAmount,
        boolean confirmedBalanceKnown, String confirmedBalanceAmount,
        List<ConfirmRow> confirmations) {

    /** 剩余预估调整历史行 (amount 可空 = unknown) */
    public record AdjustmentRow(String id, String amount, boolean unknown, String basis,
            String operatorName, String createdAt) {
    }

    /** 人工确认项历史行 (item 为码, 展示词由 mapping 补) */
    public record ConfirmRow(String item, String basis, String operatorName, String createdAt) {
    }
}
