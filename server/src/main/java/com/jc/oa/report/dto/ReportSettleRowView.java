package com.jc.oa.report.dto;

import java.util.List;

/**
 * 日报结算一人一行 (tip 数据齐): 应交/按时/系统次数/未到截止/待排班 + 人事调整 + 结算次数与金额;
 * lateDates/missDates = 日期清单 (迟交带首交时刻); adjusts = 历次微调留痕 (tip 展示)。
 */
public record ReportSettleRowView(String rowId, String employeeId, String employeeName,
        int shouldDays, int onTimeDays, int lateCount, int missCount,
        int pendingCount, int unscheduledCount, int adjLate, int adjMiss,
        int settleLateCount, int settleMissCount,
        String lateAmount, String missAmount, String totalAmount,
        List<DateView> lateDates, List<DateView> missDates,
        List<DateView> pendingDates, List<DateView> unscheduledDates,
        List<AdjustView> adjusts) {

    /** 日期行 (time = 迟交首交时刻 HH:mm; 其余为空串) */
    public record DateView(String date, String time) {
    }

    /** 微调留痕行 */
    public record AdjustView(String at, String by, int lateDelta, int missDelta, String reason) {
    }
}