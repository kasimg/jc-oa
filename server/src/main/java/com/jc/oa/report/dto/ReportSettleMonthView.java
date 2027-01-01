package com.jc.oa.report.dto;

import java.util.List;

/**
 * 日报结算月视图: 考勤组×周期月头状态 + 一人一行 + 当前周期预览标记 + 周期窗口。
 * currentMonth = true 时只能看/重算, 不能确认、不能微调 (保密区排班制组按 21~20 周期结束判定)。
 */
public record ReportSettleMonthView(int year, int month, int status, String statusText,
        boolean currentMonth, boolean confirmed, String startMonth,
        String groupId, String groupName, String periodStart, String periodEnd,
        List<ReportSettleRowView> rows) {
}