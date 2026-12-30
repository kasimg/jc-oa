package com.jc.oa.report.service.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery.CalendarWindow;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.entity.WorkReportEntity;
import com.jc.oa.report.mapper.WorkReportMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 日报结算事实装配 (支撑件): ① 考勤日历按 45 天一段懒装载缓存成 DayFacts;
 * ② 工作汇报行 → 期归属日到首交时刻 (一人一期一行, 覆盖不改 createdAt, D11)。
 * 结算重算与填报状态行/提醒共用 (判定口径单源在 ReportSettleJudgeSupport)。
 */
public final class ReportSettleFactsSupport {

    private ReportSettleFactsSupport() {
    }

    /** 员工日历事实 (段缓存; 每段一次 DB 往返) */
    public static ReportSettleJudgeSupport.DayFacts dayFacts(AttendanceReportCalendarQuery query,
            long employeeId) {
        return new ChunkedDayFacts(query, employeeId);
    }

    /** 期归属日 → 首交时刻行 (区间内的行; 同键取更早时刻兜脏数据) */
    public static List<ReportSettleJudgeSupport.SubmitRow> submitsOf(WorkReportMapper mapper,
            Long sysUserId, LocalDate start, LocalDate end) {
        Map<LocalDate, LocalDateTime> merged = new LinkedHashMap<>();
        if (sysUserId != null) {
            for (WorkReportEntity row : mapper.selectList(Wrappers.<WorkReportEntity>lambdaQuery()
                    .eq(WorkReportEntity::getReporterUserId, sysUserId)
                    .ge(WorkReportEntity::getPeriodDate, start)
                    .le(WorkReportEntity::getPeriodDate, end))) {
                LocalDateTime at = row.getCreatedAt();
                merged.merge(row.getPeriodDate(), at, (a, b) -> a.isBefore(b) ? a : b);
            }
        }
        return merged.entrySet().stream()
                .map(entry -> new ReportSettleJudgeSupport.SubmitRow(entry.getKey(), entry.getValue()))
                .toList();
    }

    /** 分段缓存日历事实 (纯内存判定, 不触库) */
    private static final class ChunkedDayFacts implements ReportSettleJudgeSupport.DayFacts {

        private final AttendanceReportCalendarQuery query;
        private final long employeeId;
        private final Map<LocalDate, Boolean> workdays = new LinkedHashMap<>();
        private final Map<LocalDate, Boolean> unscheduled = new LinkedHashMap<>();
        private final Map<LocalDate, Boolean> fullLeaves = new LinkedHashMap<>();
        private LocalDate loadedStart;
        private LocalDate loadedEnd;

        ChunkedDayFacts(AttendanceReportCalendarQuery query, long employeeId) {
            this.query = query;
            this.employeeId = employeeId;
        }

        @Override
        public boolean workday(LocalDate date) {
            load(date);
            return workdays.getOrDefault(date, false);
        }

        @Override
        public boolean unscheduled(LocalDate date) {
            load(date);
            return unscheduled.getOrDefault(date, false);
        }

        @Override
        public boolean fullLeave(LocalDate date) {
            load(date);
            return fullLeaves.getOrDefault(date, false);
        }

        private void load(LocalDate date) {
            if (loadedStart != null && !date.isBefore(loadedStart) && !date.isAfter(loadedEnd)) {
                return;
            }
            loadedStart = date;
            loadedEnd = date.plusDays(ReportConstants.SETTLE_CHUNK_DAYS - 1);
            CalendarWindow window = query.windowOf(employeeId, loadedStart, loadedEnd);
            workdays.clear();
            unscheduled.clear();
            fullLeaves.clear();
            for (LocalDate day = loadedStart; !day.isAfter(loadedEnd); day = day.plusDays(1)) {
                boolean work = window.workdays().contains(day);
                workdays.put(day, work);
                unscheduled.put(day, !work && window.unscheduledDays().contains(day));
                fullLeaves.put(day, window.fullLeaveDays().contains(day));
            }
        }
    }
}