package com.jc.oa.report.dto;

import java.util.List;

/**
 * 日报结算月视图: 月头状态 + 一人一行 + 当月预览标记。
 * currentMonth = true 时只能看/重算, 不能确认、不能微调。
 */
public record ReportSettleMonthView(int year, int month, int status, String statusText,
        boolean currentMonth, boolean confirmed, String startMonth, List<ReportSettleRowView> rows) {
}