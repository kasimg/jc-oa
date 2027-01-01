package com.jc.oa.report.mapping;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery.SettlePeriod;
import com.jc.oa.report.dto.ReportSettleMonthView;
import com.jc.oa.report.dto.ReportSettleRowView;
import com.jc.oa.report.entity.ReportSettleAdjustLogEntity;
import com.jc.oa.report.entity.ReportSettleMonthEntity;
import com.jc.oa.report.entity.ReportSettleRowEntity;
import com.jc.oa.report.enums.ReportSettleStatusEnum;
import com.jc.oa.report.service.support.ReportSettleAmountSupport;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 日报结算实体 → 视图 (纯静态, 零注入): 月视图 + 一人一行 (含 tip 日期清单与历次微调)。
 * 结算次数 = max(0, 系统 + 调整); 金额由写服务按结算次数重算落库, 视图直接显快照值。
 */
public final class ReportSettleMapping {

    /** JSONB 日期元素形状 [{date,time}] */
    private record DateValue(String date, String time) {
    }

    private ReportSettleMapping() {
    }

    /** 月视图 (head 空 = 从未重算: 未确认 + 空行集; period = 该考勤组周期窗口) */
    public static ReportSettleMonthView monthView(ReportSettleMonthEntity head, SettlePeriod period,
            int year, int month, boolean currentMonth, String startMonth,
            List<ReportSettleRowEntity> rows,
            Map<Long, List<ReportSettleAdjustLogEntity>> adjusts) {
        int status = head == null ? 0 : intOrZero(head.getStatus());
        List<ReportSettleRowView> views = new ArrayList<>();
        for (ReportSettleRowEntity row : rows) {
            views.add(rowView(row, adjusts.getOrDefault(row.getId(), List.of())));
        }
        return new ReportSettleMonthView(year, month, status,
                ReportSettleStatusEnum.textOf(status), currentMonth, status == 1, startMonth,
                String.valueOf(period.groupId()), period.groupName(),
                OaTime.DATE.format(period.start()), OaTime.DATE.format(period.end()), views);
    }

    /** 人月行视图 (结算次数与调整留痕齐) */
    public static ReportSettleRowView rowView(ReportSettleRowEntity row,
            List<ReportSettleAdjustLogEntity> adjusts) {
        int late = intOrZero(row.getLateCount());
        int miss = intOrZero(row.getMissCount());
        int adjLate = intOrZero(row.getAdjLate());
        int adjMiss = intOrZero(row.getAdjMiss());
        List<ReportSettleRowView.AdjustView> adjustViews = new ArrayList<>();
        for (ReportSettleAdjustLogEntity log : adjusts) {
            adjustViews.add(new ReportSettleRowView.AdjustView(
                    OaTime.MINUTE.format(log.getCreatedAt()), String.valueOf(log.getCreatedBy()),
                    intOrZero(log.getLateDelta()), intOrZero(log.getMissDelta()), log.getReason()));
        }
        return new ReportSettleRowView(String.valueOf(row.getId()), String.valueOf(row.getEmployeeId()),
                row.getEmployeeName(), intOrZero(row.getShouldDays()), intOrZero(row.getOnTimeDays()),
                late, miss, intOrZero(row.getPendingCount()), intOrZero(row.getUnscheduledCount()),
                adjLate, adjMiss, ReportSettleAmountSupport.settledCount(late, adjLate),
                ReportSettleAmountSupport.settledCount(miss, adjMiss),
                moneyText(row.getLateAmount()), moneyText(row.getMissAmount()),
                moneyText(row.getTotalAmount()),
                dateViews(row.getLateDates()), dateViews(row.getMissDates()),
                dateViews(row.getPendingDates()), dateViews(row.getUnscheduledDates()),
                adjustViews);
    }

    /** 日期清单 JSON → 视图元素 */
    private static List<ReportSettleRowView.DateView> dateViews(String json) {
        List<ReportSettleRowView.DateView> out = new ArrayList<>();
        for (DateValue value : OaJsonb.readList(json, DateValue.class)) {
            out.add(new ReportSettleRowView.DateView(value.date(), value.time()));
        }
        return out;
    }

    private static String moneyText(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.toPlainString() : value.toPlainString();
    }

    private static int intOrZero(Integer value) {
        return value == null ? 0 : value;
    }
}