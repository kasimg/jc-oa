package com.jc.oa.accounting.mapping;

import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.dto.ProjectForecastRowView;
import com.jc.oa.accounting.dto.ProjectForecastRowView.ConfirmView;
import com.jc.oa.accounting.dto.ProjectForecastRowView.ForecastAdjustmentView;
import com.jc.oa.accounting.service.ProjectAccountingResult;
import com.jc.oa.accounting.service.ProjectAccountingResult.AdjustmentRow;
import com.jc.oa.accounting.service.ProjectAccountingResult.ConfirmRow;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 项目经营核算纯映射单源: 金额/时间字符串、状态与项目词面、结果→行视图、快照规范化 JSON 与留痕标签。
 */
public final class ProjectForecastMapping {

    private static final String KEY_ACCOUNTING_STATE = "accountingState";
    private static final String KEY_RESULT_STATE = "resultState";

    /** 留痕字段标签 (键 = 快照 map 键, 金额键含 Amount 命中金额敏感分类) */
    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry(KEY_ACCOUNTING_STATE, "经营核算状态"),
            Map.entry(KEY_RESULT_STATE, "经营结果判定"),
            Map.entry("workEnded", "项目工作已结束"),
            Map.entry("customerSettled", "客户已结算"),
            Map.entry("settlementMissing", "结算缺失"),
            Map.entry("missingSettlementMonths", "结算缺口月份"),
            Map.entry("revenueConfirmed", "收入已确认"),
            Map.entry("supplierCostConfirmed", "供应商成本已确认"),
            Map.entry("otherExpenseConfirmed", "其他费用已确认"),
            Map.entry("expenseConfirmedComplete", "支出均已确认"),
            Map.entry("revenueOriginalKnown", "原始预估收入是否已知"),
            Map.entry("revenueOriginalAmount", "原始预估收入金额"),
            Map.entry("revenueConfirmedKnown", "已确认收入是否已知"),
            Map.entry("revenueConfirmedAmount", "已确认收入金额"),
            Map.entry("revenueRemainingKnown", "剩余预估收入是否已知"),
            Map.entry("revenueRemainingAmount", "剩余预估收入金额"),
            Map.entry("revenueLatestKnown", "最新预估收入是否已知"),
            Map.entry("revenueLatestAmount", "最新预估收入金额"),
            Map.entry("revenueDeviationKnown", "收入偏差是否已知"),
            Map.entry("revenueDeviationAmount", "收入偏差金额"),
            Map.entry("expenseOriginalKnown", "原始预估支出是否已知"),
            Map.entry("expenseOriginalAmount", "原始预估支出金额"),
            Map.entry("expenseRemainingKnown", "剩余预估支出是否已知"),
            Map.entry("expenseRemainingAmount", "剩余预估支出金额"),
            Map.entry("expenseLatestKnown", "最新预估支出是否已知"),
            Map.entry("expenseLatestAmount", "最新预估支出金额"),
            Map.entry("expenseDeviationKnown", "支出偏差是否已知"),
            Map.entry("expenseDeviationAmount", "支出偏差金额"),
            Map.entry("expenseConfirmedAmount", "已确认支出金额"),
            Map.entry("supplierCostAmount", "已确认供应商成本金额"),
            Map.entry("otherExpenseAmount", "已确认其他费用金额"),
            Map.entry("internalBaseCostAmount", "已确认内部基地成本金额"),
            Map.entry("expectedBalanceKnown", "预计结余是否已知"),
            Map.entry("expectedBalanceAmount", "预计结余金额"),
            Map.entry("confirmedBalanceKnown", "已确认结余是否已知"),
            Map.entry("confirmedBalanceAmount", "已确认结余金额"));

    private ProjectForecastMapping() {
    }

    /** 金额到分字符串 (null 保留 null, 表示未知/缺失) */
    public static String money(BigDecimal value) {
        return value == null ? null : OaMoneyUtils.moneyText(value);
    }

    /** 时间字符串 (空 → 空串) */
    public static String dateTime(LocalDateTime value) {
        return value == null ? "" : OaTime.DATE_TIME.format(value);
    }

    /** 经营核算状态码 → 展示词 */
    public static String stateText(String code) {
        return switch (OaTexts.text(code)) {
            case ProjectAccountingConstants.STATE_RUNNING -> ProjectAccountingConstants.STATE_RUNNING_TEXT;
            case ProjectAccountingConstants.STATE_PENDING -> ProjectAccountingConstants.STATE_PENDING_TEXT;
            case ProjectAccountingConstants.STATE_COMPLETED -> ProjectAccountingConstants.STATE_COMPLETED_TEXT;
            default -> "";
        };
    }

    /** 经营结果判定码 → 展示词 */
    public static String resultStateText(String code) {
        return switch (OaTexts.text(code)) {
            case ProjectAccountingConstants.RESULT_PENDING -> ProjectAccountingConstants.RESULT_PENDING_TEXT;
            case ProjectAccountingConstants.RESULT_SETTLEMENT_MISSING ->
                    ProjectAccountingConstants.RESULT_SETTLEMENT_MISSING_TEXT;
            case ProjectAccountingConstants.RESULT_PROFIT -> ProjectAccountingConstants.RESULT_PROFIT_TEXT;
            case ProjectAccountingConstants.RESULT_LOSS -> ProjectAccountingConstants.RESULT_LOSS_TEXT;
            case ProjectAccountingConstants.RESULT_EVEN -> ProjectAccountingConstants.RESULT_EVEN_TEXT;
            default -> "";
        };
    }

    /** 预估类别入参归一 (接受码或展示词; 非法 → "") */
    public static String kindCode(String raw) {
        String value = OaTexts.trim(raw);
        if (ProjectAccountingConstants.KIND_REVENUE.equals(value)
                || ProjectAccountingConstants.KIND_REVENUE_TEXT.equals(value)) {
            return ProjectAccountingConstants.KIND_REVENUE;
        }
        if (ProjectAccountingConstants.KIND_EXPENSE.equals(value)
                || ProjectAccountingConstants.KIND_EXPENSE_TEXT.equals(value)) {
            return ProjectAccountingConstants.KIND_EXPENSE;
        }
        return "";
    }

    /** 预估类别展示词 (码 → 收入/支出; 未知码回空串) */
    public static String kindCodeText(String code) {
        return switch (OaTexts.text(code)) {
            case ProjectAccountingConstants.KIND_REVENUE -> ProjectAccountingConstants.KIND_REVENUE_TEXT;
            case ProjectAccountingConstants.KIND_EXPENSE -> ProjectAccountingConstants.KIND_EXPENSE_TEXT;
            default -> "";
        };
    }

    /** 确认项入参归一 (接受码或展示词; 非法 → "") */
    public static String itemCode(String raw) {
        String value = OaTexts.trim(raw);
        if (ProjectAccountingConstants.ITEM_REVENUE.equals(value)
                || ProjectAccountingConstants.ITEM_REVENUE_TEXT.equals(value)) {
            return ProjectAccountingConstants.ITEM_REVENUE;
        }
        if (ProjectAccountingConstants.ITEM_SUPPLIER_COST.equals(value)
                || ProjectAccountingConstants.ITEM_SUPPLIER_COST_TEXT.equals(value)) {
            return ProjectAccountingConstants.ITEM_SUPPLIER_COST;
        }
        if (ProjectAccountingConstants.ITEM_OTHER_EXPENSE.equals(value)
                || ProjectAccountingConstants.ITEM_OTHER_EXPENSE_TEXT.equals(value)) {
            return ProjectAccountingConstants.ITEM_OTHER_EXPENSE;
        }
        return "";
    }

    /** 确认项展示词 */
    public static String itemText(String item) {
        return switch (OaTexts.text(item)) {
            case ProjectAccountingConstants.ITEM_REVENUE -> ProjectAccountingConstants.ITEM_REVENUE_TEXT;
            case ProjectAccountingConstants.ITEM_SUPPLIER_COST -> ProjectAccountingConstants.ITEM_SUPPLIER_COST_TEXT;
            case ProjectAccountingConstants.ITEM_OTHER_EXPENSE -> ProjectAccountingConstants.ITEM_OTHER_EXPENSE_TEXT;
            default -> "";
        };
    }

    /** 结果 → 对外行视图 (字段级脱敏由 Jackson @Masked 承载) */
    public static ProjectForecastRowView rowView(ProjectAccountingResult r) {
        return new ProjectForecastRowView(
                r.project(), r.projectName(), r.accountingState(), r.accountingStateText(), r.workEnded(),
                r.customerSettled(), r.settlementMissing(), r.missingSettlementMonths(),
                r.revenueConfirmed(), r.supplierCostConfirmed(), r.otherExpenseConfirmed(),
                r.expenseConfirmedComplete(),
                r.revenueOriginalKnown(), r.revenueOriginalAmount(), r.revenueOriginalBasis(),
                r.revenueOriginalBy(), r.revenueOriginalAt(),
                r.revenueConfirmedKnown(), r.revenueConfirmedAmount(),
                r.revenueRemainingKnown(), r.revenueRemainingAmount(), r.revenueRemainingBasis(),
                r.revenueRemainingBy(), r.revenueRemainingAt(),
                r.revenueLatestKnown(), r.revenueLatestAmount(),
                r.revenueDeviationKnown(), r.revenueDeviationAmount(),
                adjustments(r.revenueAdjustments()),
                r.expenseOriginalKnown(), r.expenseOriginalAmount(), r.expenseOriginalBasis(),
                r.expenseOriginalBy(), r.expenseOriginalAt(),
                r.expenseConfirmedAmount(), r.supplierCostAmount(), r.otherExpenseAmount(),
                r.internalBaseCostAmount(),
                r.expenseRemainingKnown(), r.expenseRemainingAmount(), r.expenseRemainingBasis(),
                r.expenseRemainingBy(), r.expenseRemainingAt(),
                r.expenseLatestKnown(), r.expenseLatestAmount(),
                r.expenseDeviationKnown(), r.expenseDeviationAmount(),
                adjustments(r.expenseAdjustments()),
                r.resultState(), r.resultStateText(),
                r.expectedBalanceKnown(), r.expectedBalanceAmount(),
                r.confirmedBalanceKnown(), r.confirmedBalanceAmount(),
                confirms(r.confirmations()));
    }

    private static List<ForecastAdjustmentView> adjustments(List<AdjustmentRow> rows) {
        List<ForecastAdjustmentView> out = new ArrayList<>();
        for (AdjustmentRow row : rows) {
            out.add(new ForecastAdjustmentView(row.id(), row.amount(), row.unknown(), row.basis(),
                    row.operatorName(), row.createdAt()));
        }
        return out;
    }

    private static List<ConfirmView> confirms(List<ConfirmRow> rows) {
        List<ConfirmView> out = new ArrayList<>();
        for (ConfirmRow row : rows) {
            out.add(new ConfirmView(row.item(), itemText(row.item()), row.basis(),
                    row.operatorName(), row.createdAt()));
        }
        return out;
    }

    /** 重算结果规范化 map (键序固定, 供快照 JSON 与前后比对; 布尔/字符串/月份数组) */
    public static Map<String, Object> snapshotMap(ProjectAccountingResult r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put(KEY_ACCOUNTING_STATE, r.accountingState());
        m.put(KEY_RESULT_STATE, r.resultState());
        m.put("workEnded", r.workEnded());
        m.put("customerSettled", r.customerSettled());
        m.put("settlementMissing", r.settlementMissing());
        m.put("missingSettlementMonths", r.missingSettlementMonths());
        m.put("revenueConfirmed", r.revenueConfirmed());
        m.put("supplierCostConfirmed", r.supplierCostConfirmed());
        m.put("otherExpenseConfirmed", r.otherExpenseConfirmed());
        m.put("expenseConfirmedComplete", r.expenseConfirmedComplete());
        m.put("revenueOriginalKnown", r.revenueOriginalKnown());
        m.put("revenueOriginalAmount", r.revenueOriginalAmount());
        m.put("revenueConfirmedKnown", r.revenueConfirmedKnown());
        m.put("revenueConfirmedAmount", r.revenueConfirmedAmount());
        m.put("revenueRemainingKnown", r.revenueRemainingKnown());
        m.put("revenueRemainingAmount", r.revenueRemainingAmount());
        m.put("revenueLatestKnown", r.revenueLatestKnown());
        m.put("revenueLatestAmount", r.revenueLatestAmount());
        m.put("revenueDeviationKnown", r.revenueDeviationKnown());
        m.put("revenueDeviationAmount", r.revenueDeviationAmount());
        m.put("expenseOriginalKnown", r.expenseOriginalKnown());
        m.put("expenseOriginalAmount", r.expenseOriginalAmount());
        m.put("expenseRemainingKnown", r.expenseRemainingKnown());
        m.put("expenseRemainingAmount", r.expenseRemainingAmount());
        m.put("expenseLatestKnown", r.expenseLatestKnown());
        m.put("expenseLatestAmount", r.expenseLatestAmount());
        m.put("expenseDeviationKnown", r.expenseDeviationKnown());
        m.put("expenseDeviationAmount", r.expenseDeviationAmount());
        m.put("expenseConfirmedAmount", r.expenseConfirmedAmount());
        m.put("supplierCostAmount", r.supplierCostAmount());
        m.put("otherExpenseAmount", r.otherExpenseAmount());
        m.put("internalBaseCostAmount", r.internalBaseCostAmount());
        m.put("expectedBalanceKnown", r.expectedBalanceKnown());
        m.put("expectedBalanceAmount", r.expectedBalanceAmount());
        m.put("confirmedBalanceKnown", r.confirmedBalanceKnown());
        m.put("confirmedBalanceAmount", r.confirmedBalanceAmount());
        return m;
    }

    /** 空快照基线 (无历史快照时比对基准: 全部布尔 false / 金额 null / 月份空表 / 状态空串) */
    public static Map<String, Object> emptySnapshotMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        for (String key : List.of(KEY_ACCOUNTING_STATE, KEY_RESULT_STATE, "revenueOriginalAmount",
                "revenueConfirmedAmount", "revenueRemainingAmount", "revenueLatestAmount",
                "revenueDeviationAmount", "expenseOriginalAmount", "expenseRemainingAmount",
                "expenseLatestAmount", "expenseDeviationAmount", "expenseConfirmedAmount",
                "supplierCostAmount", "otherExpenseAmount", "internalBaseCostAmount",
                "expectedBalanceAmount", "confirmedBalanceAmount")) {
            m.put(key, null);
        }
        for (String key : List.of("workEnded", "customerSettled", "settlementMissing",
                "revenueConfirmed", "supplierCostConfirmed", "otherExpenseConfirmed",
                "expenseConfirmedComplete", "revenueOriginalKnown", "revenueConfirmedKnown",
                "revenueRemainingKnown", "revenueLatestKnown", "revenueDeviationKnown",
                "expenseOriginalKnown", "expenseRemainingKnown", "expenseLatestKnown",
                "expenseDeviationKnown", "expectedBalanceKnown", "confirmedBalanceKnown")) {
            m.put(key, false);
        }
        m.put("missingSettlementMonths", List.of());
        return m;
    }

    /** 轨迹标签 (未知键原样返回) */
    public static String labelOf(String key) {
        return LABELS.getOrDefault(key, key);
    }

    /** 轨迹展示值: 状态码转展示词, 其他原样 */
    public static Object trailValue(String key, Object value) {
        if (KEY_ACCOUNTING_STATE.equals(key)) {
            return stateText(OaTexts.text(value));
        }
        if (KEY_RESULT_STATE.equals(key)) {
            return resultStateText(OaTexts.text(value));
        }
        return value;
    }
}
