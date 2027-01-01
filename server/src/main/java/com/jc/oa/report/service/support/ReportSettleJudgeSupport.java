package com.jc.oa.report.service.support;

import com.jc.oa.report.ReportConstants;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * 日报结算判定 (纯静态, 零注入; 方案档 §2.2 的可执行版, D2–D13、D29):
 * 应交日 = 考勤组日历上班 ∧ 在职窗口 ∧ 非整天请假; 截止日 = 其后第一个上班且非整天请假的日子;
 * 已交 = 期归属日落在 [X, D) 内有行 (首交时刻定判定, 重交不改); 按时线 09:30、漏交线 = 窗口起点。
 * 找不到截止日: 排班制未排到 = 待排班; 越过最后工作日 = 当场判 (已交按时, 未交已结束月记漏交, D9)。
 * 日历事实由调用方提供 (DayFacts), 本类不触库 —— 表驱动测试唯一被测面。
 */
public final class ReportSettleJudgeSupport {

    /** 日判定码 */
    public enum Verdict {
        ON_TIME, LATE, MISS, PENDING, UNSCHEDULED
    }

    /** 日历事实 (调用方实现; 测试用内存映射) */
    public interface DayFacts {

        boolean workday(LocalDate date);

        /** 排班制组该日从未排过班 (待排班信号; 固定制恒 false) */
        boolean unscheduled(LocalDate date);

        /** 该日整天请假 (免交且顺延) */
        boolean fullLeave(LocalDate date);
    }

    /** 日期 + 时刻 (迟交带首交时刻; 其余时刻空) */
    public record DateEntry(LocalDate date, LocalDateTime time) {
    }

    /** 期归属日 → 首交时刻行 (一人一期一行; 首交定判定, D11) */
    public record SubmitRow(LocalDate periodDate, LocalDateTime firstSubmitAt) {
    }

    /** 单篇判定 */
    public record DayVerdict(LocalDate dueDate, Verdict verdict, LocalDateTime firstSubmitAt,
            boolean leaveMiss) {
    }

    /** 月汇总结果 (shouldDays = 五类之和, 不变量见任务计划 §3.2) */
    public record MonthResult(List<DayVerdict> days, int shouldDays, int onTimeDays, int lateCount,
            int missCount, int pendingCount, int unscheduledCount, boolean leaveMiss,
            List<DateEntry> lateEntries, List<DateEntry> missEntries,
            List<DateEntry> pendingEntries, List<DateEntry> unscheduledEntries) {
    }

    private ReportSettleJudgeSupport() {
    }

    /**
     * 判一个人一个结算月。
     *
     * @param month          结算月
     * @param now            判定时刻 (today = now.toLocalDate())
     * @param windowStart    窗口起点/漏交线 (sys_config report.period_start, 17:50)
     * @param onTimeLine     按时线 (09:30 硬编码)
     * @param hireDate       入职日 (空 = 不截断应交日)
     * @param lastWorkDay    已确认最后工作日 (空 = 在职; 排班制越过 = 再无上班日)
     * @param scheduledGroup 排班制组 (是 = 未排班日可判待排班)
     * @param firstSubmit    期归属日 → 首交时刻行集 (work_report 行, 一人一期一行)
     */
    public static MonthResult judge(YearMonth month, LocalDateTime now, LocalTime windowStart,
            LocalTime onTimeLine, LocalDate hireDate, LocalDate lastWorkDay, boolean scheduledGroup,
            DayFacts facts, List<SubmitRow> firstSubmit) {
        return judgeWindow(month.atDay(1), month.atEndOfMonth(), now, windowStart, onTimeLine,
                hireDate, lastWorkDay, scheduledGroup, facts, firstSubmit);
    }

    /** 按任意周期窗口判定 (自然月 / 保密区排班制组 21~20 周期共用; 区间结束日 < 今天 = 已结束) */
    public static MonthResult judgeWindow(LocalDate start, LocalDate end, LocalDateTime now,
            LocalTime windowStart, LocalTime onTimeLine, LocalDate hireDate, LocalDate lastWorkDay,
            boolean scheduledGroup, DayFacts facts, List<SubmitRow> firstSubmit) {
        boolean windowEnded = end.isBefore(now.toLocalDate());
        List<DayVerdict> days = new ArrayList<>();
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            if (dueDay(date, hireDate, lastWorkDay, facts)) {
                days.add(judgeOne(date, now, windowStart, onTimeLine, windowEnded, lastWorkDay,
                        scheduledGroup, facts, firstSubmit));
            }
        }
        return summarize(days);
    }

    /** 应交日 = 在职窗口内 ∧ 上班 ∧ 非整天请假 */
    private static boolean dueDay(LocalDate date, LocalDate hireDate, LocalDate lastWorkDay,
            DayFacts facts) {
        if (hireDate != null && date.isBefore(hireDate)) {
            return false;
        }
        if (lastWorkDay != null && date.isAfter(lastWorkDay)) {
            return false;
        }
        return facts.workday(date) && !facts.fullLeave(date);
    }

    /** 截止日搜索结果 (date 空 = 无; unscheduled = 排班制未排到) */
    public record DeadlineResult(LocalDate date, boolean unscheduled) {
    }

    /** 内部截止日搜索 (与 DeadlineResult 同形, 供判定直用) */
    private record Deadline(LocalDate date, boolean unscheduled) {
    }

    /** 截止日单点 (填报状态行/提醒复用; 口径与判定同源) */
    public static DeadlineResult deadlineOf(LocalDate dueDate, LocalDate lastWorkDay,
            boolean scheduledGroup, DayFacts facts) {
        Deadline deadline = findDeadline(dueDate, lastWorkDay, scheduledGroup, facts);
        return new DeadlineResult(deadline.date(), deadline.unscheduled());
    }

    /**
     * 截止日 = X 后第一个上班且非整天请假的日子。排班制越过最后工作日 = 再无上班日折 null;
     * 排班制「从未排班」= 待排班信号; 固定制不看最后工作日 (该篇仍可交到下一个上班日)。
     */
    private static Deadline findDeadline(LocalDate dueDate, LocalDate lastWorkDay,
            boolean scheduledGroup, DayFacts facts) {
        LocalDate scanEnd = dueDate.plusDays(ReportConstants.DEADLINE_SCAN_DAYS);
        for (LocalDate date = dueDate.plusDays(1); !date.isAfter(scanEnd); date = date.plusDays(1)) {
            if (scheduledGroup && lastWorkDay != null && date.isAfter(lastWorkDay)) {
                return new Deadline(null, false);
            }
            if (scheduledGroup && facts.unscheduled(date)) {
                return new Deadline(null, true);
            }
            if (!facts.fullLeave(date) && facts.workday(date)) {
                return new Deadline(date, false);
            }
        }
        return new Deadline(null, false);
    }

    /** 单篇判定 (D2–D9) */
    private static DayVerdict judgeOne(LocalDate dueDate, LocalDateTime now, LocalTime windowStart,
            LocalTime onTimeLine, boolean monthEnded, LocalDate lastWorkDay, boolean scheduledGroup,
            DayFacts facts, List<SubmitRow> firstSubmit) {
        Deadline deadline = findDeadline(dueDate, lastWorkDay, scheduledGroup, facts);
        if (deadline.date() == null) {
            return noDeadlineVerdict(dueDate, deadline, monthEnded, firstSubmit);
        }
        LocalDateTime submit = firstSubmitAt(dueDate, deadline.date(), firstSubmit);
        if (submit != null) {
            boolean late = submit.isAfter(deadline.date().atTime(onTimeLine));
            return new DayVerdict(dueDate, late ? Verdict.LATE : Verdict.ON_TIME, submit, false);
        }
        return missOrPending(dueDate, deadline.date(), now, windowStart, monthEnded);
    }

    /** 无截止日: 待排班 / 越过最后工作日 (D9 当场判; 当月预览仍记未到截止) */
    private static DayVerdict noDeadlineVerdict(LocalDate dueDate, Deadline deadline,
            boolean monthEnded, List<SubmitRow> firstSubmit) {
        if (deadline.unscheduled()) {
            return new DayVerdict(dueDate, Verdict.UNSCHEDULED,
                    firstSubmitAt(dueDate, null, firstSubmit), false);
        }
        LocalDateTime submit = firstSubmitAt(dueDate, null, firstSubmit);
        if (submit != null) {
            return new DayVerdict(dueDate, Verdict.ON_TIME, submit, false);
        }
        return new DayVerdict(dueDate, monthEnded ? Verdict.MISS : Verdict.PENDING, null, monthEnded);
    }

    /**
     * 未交判定: now ≥ D 窗口起点 → 漏交; 今天就是 D → 未到截止; 今天早于 D → 已结束月当场记漏交
     * (D9, leaveMiss = true), 当月预览记未到截止。
     */
    private static DayVerdict missOrPending(LocalDate dueDate, LocalDate deadline,
            LocalDateTime now, LocalTime windowStart, boolean monthEnded) {
        LocalDateTime missLine = deadline.atTime(windowStart);
        if (!now.isBefore(missLine)) {
            return new DayVerdict(dueDate, Verdict.MISS, null, false);
        }
        if (now.toLocalDate().isEqual(deadline)) {
            return new DayVerdict(dueDate, Verdict.PENDING, null, false);
        }
        if (now.toLocalDate().isBefore(deadline)) {
            boolean miss = monthEnded;
            return new DayVerdict(dueDate, miss ? Verdict.MISS : Verdict.PENDING, null, miss);
        }
        return new DayVerdict(dueDate, Verdict.MISS, null, false);
    }

    /** [dueDate, deadline) 内最早首交 (deadline 空 = 不限上界); 无 = null */
    private static LocalDateTime firstSubmitAt(LocalDate dueDate, LocalDate deadline,
            List<SubmitRow> firstSubmit) {
        LocalDateTime earliest = null;
        for (SubmitRow row : firstSubmit) {
            LocalDate period = row.periodDate();
            if (period.isBefore(dueDate)) {
                continue;
            }
            if (deadline != null && !period.isBefore(deadline)) {
                continue;
            }
            LocalDateTime time = row.firstSubmitAt();
            if (time != null && (earliest == null || time.isBefore(earliest))) {
                earliest = time;
            }
        }
        return earliest;
    }

    /** 月汇总 (计数与清单) */
    private static MonthResult summarize(List<DayVerdict> days) {
        int onTime = 0;
        int late = 0;
        int miss = 0;
        int pending = 0;
        int unscheduled = 0;
        boolean leaveMiss = false;
        List<DateEntry> lateEntries = new ArrayList<>();
        List<DateEntry> missEntries = new ArrayList<>();
        List<DateEntry> pendingEntries = new ArrayList<>();
        List<DateEntry> unscheduledEntries = new ArrayList<>();
        for (DayVerdict day : days) {
            switch (day.verdict()) {
                case ON_TIME -> onTime++;
                case LATE -> {
                    late++;
                    lateEntries.add(new DateEntry(day.dueDate(), day.firstSubmitAt()));
                }
                case MISS -> {
                    miss++;
                    missEntries.add(new DateEntry(day.dueDate(), day.firstSubmitAt()));
                    leaveMiss = leaveMiss || day.leaveMiss();
                }
                case PENDING -> {
                    pending++;
                    pendingEntries.add(new DateEntry(day.dueDate(), null));
                }
                case UNSCHEDULED -> {
                    unscheduled++;
                    unscheduledEntries.add(new DateEntry(day.dueDate(), null));
                }
            }
        }
        return new MonthResult(days, days.size(), onTime, late, miss, pending, unscheduled,
                leaveMiss, lateEntries, missEntries, pendingEntries, unscheduledEntries);
    }
}