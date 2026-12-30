package com.jc.oa.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.report.service.support.ReportSettleAmountSupport;
import com.jc.oa.report.service.support.ReportSettleJudgeSupport;
import com.jc.oa.report.service.support.ReportSettleJudgeSupport.DayFacts;
import com.jc.oa.report.service.support.ReportSettleJudgeSupport.MonthResult;
import com.jc.oa.report.service.support.ReportSettleJudgeSupport.Verdict;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 日报结算判定表驱动测试 (任务计划 §3.1; 业务例子表逐行照方案档 §2.7):
 * 输入 = 日历事实 (上班/从未排班/整天假) + 首交事实 + 判定时刻, 输出 = 逐日判定与月计数。
 * 2026-11: 11-02 周一, 11-06 周五, 11-09 周一, 11-12 周四, 11-13 周五, 11-30 周一。
 */
class ReportSettleJudgeSupportTest {

    private static final LocalTime START = LocalTime.parse("17:50");
    private static final LocalTime ON_TIME = LocalTime.parse("09:30");
    private static final YearMonth NOV = YearMonth.of(2026, 11);

    private static DayFacts facts(Set<LocalDate> workdays, Set<LocalDate> unscheduled,
            Set<LocalDate> fullLeave) {
        return new DayFacts() {
            @Override
            public boolean workday(LocalDate date) {
                return workdays.contains(date);
            }

            @Override
            public boolean unscheduled(LocalDate date) {
                return unscheduled.contains(date);
            }

            @Override
            public boolean fullLeave(LocalDate date) {
                return fullLeave.contains(date);
            }
        };
    }

    private static Set<LocalDate> days(LocalDate... dates) {
        return new LinkedHashSet<>(List.of(dates));
    }

    private static List<ReportSettleJudgeSupport.SubmitRow> submits(Object... pairs) {
        List<ReportSettleJudgeSupport.SubmitRow> out = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) {
            out.add(new ReportSettleJudgeSupport.SubmitRow((LocalDate) pairs[i],
                    (LocalDateTime) pairs[i + 1]));
        }
        return out;
    }

    private static MonthResult judge(LocalDateTime now, LocalDate hire, LocalDate lastWorkDay,
            DayFacts facts, List<ReportSettleJudgeSupport.SubmitRow> submits) {
        return judge(now, hire, lastWorkDay, false, facts, submits);
    }

    private static MonthResult judge(LocalDateTime now, LocalDate hire, LocalDate lastWorkDay,
            boolean scheduledGroup, DayFacts facts,
            List<ReportSettleJudgeSupport.SubmitRow> submits) {
        return ReportSettleJudgeSupport.judge(NOV, now, START, ON_TIME, hire, lastWorkDay,
                scheduledGroup, facts, submits);
    }

    private static Verdict verdictOf(MonthResult result, LocalDate dueDate) {
        return result.days().stream().filter(day -> day.dueDate().equals(dueDate))
                .map(ReportSettleJudgeSupport.DayVerdict::verdict).findFirst().orElse(null);
    }

    @Test
    @DisplayName("阶梯与分开计数: 迟交 10/30/100, 漏交 20/50/200, 每月重数不封顶")
    void ladderAmounts() {
        assertThat(ReportSettleAmountSupport.late(5)).isEqualByComparingTo(new BigDecimal("340"));
        assertThat(ReportSettleAmountSupport.miss(3)).isEqualByComparingTo(new BigDecimal("270"));
        assertThat(ReportSettleAmountSupport.late(2).add(ReportSettleAmountSupport.miss(1)))
                .isEqualByComparingTo(new BigDecimal("60"));
        assertThat(ReportSettleAmountSupport.late(3)).isEqualByComparingTo(new BigDecimal("140"));
        assertThat(ReportSettleAmountSupport.late(1)).isEqualByComparingTo(new BigDecimal("10"));
        assertThat(ReportSettleAmountSupport.settledCount(1, -5)).isZero();
    }

    @Test
    @DisplayName("按时/迟交/漏交: 09:30:00 整算按时, 09:30:01 迟交, 17:50 后未交漏交")
    void onTimeLateMiss() {
        LocalDate thu = LocalDate.of(2026, 11, 12);
        LocalDate fri = LocalDate.of(2026, 11, 13);
        DayFacts facts = facts(days(thu, fri), Set.of(), Set.of());
        LocalDateTime before = LocalDateTime.of(2026, 11, 13, 10, 0);
        MonthResult timely = judge(before, null, null, facts,
                submits(thu, LocalDateTime.of(2026, 11, 13, 9, 30, 0)));
        assertThat(verdictOf(timely, thu)).isEqualTo(Verdict.ON_TIME);

        MonthResult late = judge(before, null, null, facts,
                submits(thu, LocalDateTime.of(2026, 11, 13, 9, 30, 1)));
        assertThat(verdictOf(late, thu)).isEqualTo(Verdict.LATE);

        LocalDateTime after = LocalDateTime.of(2026, 11, 13, 17, 50, 0);
        MonthResult miss = judge(after, null, null, facts, submits());
        assertThat(verdictOf(miss, thu)).isEqualTo(Verdict.MISS);
        assertThat(miss.missCount()).isEqualTo(1);
        assertThat(verdictOf(miss, fri)).isEqualTo(Verdict.PENDING);
    }

    @Test
    @DisplayName("归期与重交: 周五 10:00 交周四那篇 = 迟交; 首交 18:02 重交不改判定")
    void attributionAndResubmit() {
        LocalDate thu = LocalDate.of(2026, 11, 12);
        LocalDate fri = LocalDate.of(2026, 11, 13);
        DayFacts facts = facts(days(thu, fri), Set.of(), Set.of());
        MonthResult late = judge(LocalDateTime.of(2026, 11, 13, 12, 0), null, null, facts,
                submits(thu, LocalDateTime.of(2026, 11, 13, 10, 0)));
        assertThat(verdictOf(late, thu)).isEqualTo(Verdict.LATE);
        MonthResult resubmit = judge(LocalDateTime.of(2026, 11, 13, 12, 0), null, null, facts,
                submits(thu, LocalDateTime.of(2026, 11, 12, 18, 2)));
        assertThat(verdictOf(resubmit, thu)).isEqualTo(Verdict.ON_TIME);
    }

    @Test
    @DisplayName("周末顺延: 周五那篇周一 09:30 前交按时, 10:00 迟交, 17:50 后漏交; 周六补交按时")
    void weekendCarry() {
        LocalDate fri = LocalDate.of(2026, 11, 6);
        LocalDate mon = LocalDate.of(2026, 11, 9);
        DayFacts facts = facts(days(fri, mon), Set.of(), Set.of());
        MonthResult sat = judge(LocalDateTime.of(2026, 11, 7, 10, 0), null, null, facts,
                submits(fri, LocalDateTime.of(2026, 11, 7, 10, 0)));
        assertThat(verdictOf(sat, fri)).isEqualTo(Verdict.ON_TIME);
        MonthResult late = judge(LocalDateTime.of(2026, 11, 9, 10, 0), null, null, facts,
                submits(fri, LocalDateTime.of(2026, 11, 9, 10, 0)));
        assertThat(verdictOf(late, fri)).isEqualTo(Verdict.LATE);
        MonthResult miss = judge(LocalDateTime.of(2026, 11, 9, 18, 0), null, null, facts, submits());
        assertThat(verdictOf(miss, fri)).isEqualTo(Verdict.MISS);
    }

    @Test
    @DisplayName("调休补班: 周六上班 → 周五那篇截止周六, 周六那篇也要交")
    void makeUpWorkday() {
        LocalDate fri = LocalDate.of(2026, 11, 6);
        LocalDate sat = LocalDate.of(2026, 11, 7);
        DayFacts facts = facts(days(fri, sat), Set.of(), Set.of());
        MonthResult result = judge(LocalDateTime.of(2026, 11, 7, 18, 0), null, null, facts,
                submits(fri, LocalDateTime.of(2026, 11, 7, 18, 0)));
        assertThat(verdictOf(result, fri)).isEqualTo(Verdict.LATE);
        assertThat(verdictOf(result, sat)).isEqualTo(Verdict.PENDING);
    }

    @Test
    @DisplayName("整天假顺延/半天假照常要交: 周一整天假 → 截止周二; 半天假仍算应交日")
    void fullLeaveCarry() {
        LocalDate fri = LocalDate.of(2026, 11, 6);
        LocalDate mon = LocalDate.of(2026, 11, 9);
        LocalDate tue = LocalDate.of(2026, 11, 10);
        DayFacts full = facts(days(fri, mon, tue), Set.of(), days(mon));
        MonthResult result = judge(LocalDateTime.of(2026, 11, 10, 10, 0), null, null, full,
                submits(fri, LocalDateTime.of(2026, 11, 10, 9, 0)));
        assertThat(verdictOf(result, fri)).isEqualTo(Verdict.ON_TIME);
        assertThat(verdictOf(result, mon)).isNull();
        DayFacts half = facts(days(fri, mon), Set.of(), Set.of());
        MonthResult halfResult = judge(LocalDateTime.of(2026, 11, 9, 16, 0), null, null, half,
                submits(fri, LocalDateTime.of(2026, 11, 9, 15, 0)));
        assertThat(verdictOf(halfResult, fri)).isEqualTo(Verdict.LATE);
        assertThat(verdictOf(halfResult, mon)).isEqualTo(Verdict.PENDING);
    }

    @Test
    @DisplayName("结算时还在放假: 12-31 那篇 1-02 结算 12 月未交 → 漏交 (D9)")
    void stillOnLeaveAtSettle() {
        YearMonth dec = YearMonth.of(2026, 12);
        LocalDate dec31 = LocalDate.of(2026, 12, 31);
        Set<LocalDate> workdays = new LinkedHashSet<>();
        for (LocalDate date = dec.atDay(1); !date.isAfter(dec.atEndOfMonth());
                date = date.plusDays(1)) {
            workdays.add(date);
        }
        Set<LocalDate> leave = days(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 2));
        DayFacts facts = facts(workdays, Set.of(), leave);
        MonthResult result = ReportSettleJudgeSupport.judge(dec, LocalDateTime.of(2027, 1, 2, 10, 0),
                START, ON_TIME, null, null, false, facts, submits());
        assertThat(verdictOf(result, dec31)).isEqualTo(Verdict.MISS);
        assertThat(result.leaveMiss()).isTrue();
    }

    @Test
    @DisplayName("截止日当天: 12-01 12:00 确认 11 月, 11-30 窗口未关 → 未到截止, 不许确认")
    void deadlineTodayPending() {
        LocalDate nov30 = LocalDate.of(2026, 11, 30);
        DayFacts facts = facts(days(nov30), Set.of(), Set.of());
        MonthResult result = judge(LocalDateTime.of(2026, 11, 30, 12, 0), null, null, facts,
                submits());
        assertThat(verdictOf(result, nov30)).isEqualTo(Verdict.PENDING);
        assertThat(result.pendingEntries()).anySatisfy(entry ->
                assertThat(entry.date()).isEqualTo(nov30));
    }

    @Test
    @DisplayName("当月预览: 窗口已过的篇记漏交, 当天的篇未到截止")
    void currentMonthPreview() {
        LocalDate d19 = LocalDate.of(2026, 11, 19);
        LocalDate d20 = LocalDate.of(2026, 11, 20);
        DayFacts facts = facts(days(d19, d20), Set.of(), Set.of());
        MonthResult result = judge(LocalDateTime.of(2026, 11, 20, 18, 0), null, null, facts,
                submits());
        assertThat(verdictOf(result, d19)).isEqualTo(Verdict.MISS);
        assertThat(verdictOf(result, d20)).isEqualTo(Verdict.PENDING);
        assertThat(result.leaveMiss()).isFalse();
    }

    @Test
    @DisplayName("排班未发布: 排班制 X 之后从未排班 → 待排班, 不判迟交/漏交")
    void unscheduled() {
        LocalDate nov30 = LocalDate.of(2026, 11, 30);
        DayFacts facts = facts(days(nov30), days(LocalDate.of(2026, 12, 1)), Set.of());
        MonthResult result = judge(LocalDateTime.of(2026, 12, 5, 10, 0), null, null, true, facts,
                submits());
        assertThat(verdictOf(result, nov30)).isEqualTo(Verdict.UNSCHEDULED);
        assertThat(result.unscheduledCount()).isEqualTo(1);
        assertThat(result.lateCount()).isZero();
        assertThat(result.missCount()).isZero();
    }

    @Test
    @DisplayName("离职末篇: 最后工作日 11-20 那篇, 周一 17:50 后未交 → 漏交; 已交 → 按时")
    void lastWorkDay() {
        LocalDate nov20 = LocalDate.of(2026, 11, 20);
        LocalDate nov23 = LocalDate.of(2026, 11, 23);
        DayFacts facts = facts(days(nov20, nov23), Set.of(), Set.of());
        MonthResult miss = judge(LocalDateTime.of(2026, 11, 23, 18, 0), null, nov20, facts,
                submits());
        assertThat(verdictOf(miss, nov20)).isEqualTo(Verdict.MISS);
        MonthResult onTime = judge(LocalDateTime.of(2026, 11, 23, 18, 0), null, nov20, facts,
                submits(nov20, LocalDateTime.of(2026, 11, 20, 18, 0)));
        assertThat(verdictOf(onTime, nov20)).isEqualTo(Verdict.ON_TIME);
    }

    @Test
    @DisplayName("在职窗口与不变量: 入职前不计; 五类之和 = 应交天数")
    void hireWindowAndInvariant() {
        LocalDate nov20 = LocalDate.of(2026, 11, 20);
        LocalDate nov23 = LocalDate.of(2026, 11, 23);
        DayFacts facts = facts(days(nov20, nov23), Set.of(), Set.of());
        MonthResult result = judge(LocalDateTime.of(2026, 11, 23, 18, 0), nov20, null, facts,
                submits());
        assertThat(result.shouldDays()).isEqualTo(2);
        assertThat(result.onTimeDays() + result.lateCount() + result.missCount()
                + result.pendingCount() + result.unscheduledCount()).isEqualTo(result.shouldDays());
    }

    @Test
    @DisplayName("非应交日: 周末不在 workdays 即不计")
    void nonDueDays() {
        LocalDate sat = LocalDate.of(2026, 11, 7);
        DayFacts facts = facts(days(LocalDate.of(2026, 11, 6)), Set.of(), Set.of());
        MonthResult result = judge(LocalDateTime.of(2026, 11, 8, 10, 0), null, null, facts,
                submits());
        assertThat(result.days()).noneMatch(day -> day.dueDate().equals(sat));
    }

    @Test
    @DisplayName("多场景批量表: 计数、漏交清单与待排班清单齐全")
    void mixedMonth() {
        Set<LocalDate> workdays = new LinkedHashSet<>();
        for (int day = 2; day <= 30; day++) {
            LocalDate date = LocalDate.of(2026, 11, day);
            if (date.getDayOfWeek().getValue() <= 5) {
                workdays.add(date);
            }
        }
        Set<LocalDate> leave = days(LocalDate.of(2026, 11, 23));
        DayFacts facts = facts(workdays, Set.of(), leave);
        MonthResult result = judge(LocalDateTime.of(2026, 11, 30, 18, 0), null, null, facts,
                submits(LocalDate.of(2026, 11, 2), LocalDateTime.of(2026, 11, 2, 18, 0),
                        LocalDate.of(2026, 11, 4), LocalDateTime.of(2026, 11, 5, 10, 0)));
        assertThat(result.onTimeDays()).isEqualTo(1);
        assertThat(result.lateCount()).isEqualTo(1);
        assertThat(result.missCount()).isGreaterThan(0);
        assertThat(result.shouldDays()).isEqualTo(workdays.size() - 1);
        assertThat(result.lateEntries()).singleElement().satisfies(entry ->
                assertThat(entry.date()).isEqualTo(LocalDate.of(2026, 11, 4)));
    }
}