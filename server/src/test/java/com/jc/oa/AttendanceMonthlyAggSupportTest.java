package com.jc.oa;

import com.jc.oa.hros.attendance.AttendanceProps;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyAggSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyAggSupport.MonthlyAgg;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 月报聚合纯函数口径 (考勤月报增强刀 A): 早退 G1 化与迟到全链对称。
 * 期望值单源 docs/任务计划-考勤月报增强-2026-11-13.md §3.1 例子表 + §3.2 不变量断言。
 * 2026-07-06 为周一; 标准班全天 450 min (09:00–18:00 午休 90min)。
 */
class AttendanceMonthlyAggSupportTest {

    /** 默认参 (与 oa.attendance.* 缺省同值): 计次门槛 5 分 / 连击 3 个工作日 */
    private static final AttendanceProps PROPS = new AttendanceProps(BigDecimal.valueOf(8),
            5, 3, 480, 7, 1, BigDecimal.valueOf(5), BigDecimal.valueOf(3), 10, 20,
            BigDecimal.valueOf(2), BigDecimal.valueOf(3), BigDecimal.valueOf(4),
            BigDecimal.valueOf(30), 5, 200);

    private static final LocalDate MON = LocalDate.of(2026, 7, 6);
    private static final int SHIFT_MINUTES = 450;

    private static MonthlyAgg aggregate(List<AttendanceDailyEntity> days) {
        return AttendanceMonthlyAggSupport.aggregate(days, PROPS);
    }

    /** 保密区迟到累计规则 (早退仍连续) */
    private static MonthlyAgg aggregateConfidential(List<AttendanceDailyEntity> days) {
        return AttendanceMonthlyAggSupport.aggregate(days, PROPS, true);
    }

    /** 第 offset 日起的日结行 (迟到/早退分钟按入参; 0 = 准时) */
    private static AttendanceDailyEntity punchDay(int offset, int late, int early) {
        AttendanceDailyEntity d = new AttendanceDailyEntity();
        d.setWorkDate(MON.plusDays(offset));
        d.setStatus(early > 0 && late == 0 ? AttendanceDailyStatusEnum.EARLY.code()
                : late > 0 && early == 0 ? AttendanceDailyStatusEnum.LATE.code()
                : AttendanceDailyStatusEnum.NORMAL.code());
        d.setLateMinutes(late);
        d.setEarlyMinutes(early);
        d.setShiftMinutes(SHIFT_MINUTES);
        return d;
    }

    /** 缺卡日 (两档分钟均 0: 缺上班卡 → 迟到断, 缺下班卡 → 早退断) */
    private static AttendanceDailyEntity missCardDay(int offset) {
        AttendanceDailyEntity d = punchDay(offset, 0, 0);
        d.setStatus(AttendanceDailyStatusEnum.MISS_CARD.code());
        return d;
    }

    /** 整天请假行 (V222 起 status=6, 判罚分钟清零) */
    private static AttendanceDailyEntity leaveDay(int offset, AttendanceLeaveTypeEnum type,
            int minutes) {
        AttendanceDailyEntity d = punchDay(offset, 0, 0);
        d.setStatus(AttendanceDailyStatusEnum.LEAVE.code());
        d.setLeaveType(type.code());
        d.setLeavePortion(1);
        d.setLeaveMinutes(minutes);
        return d;
    }

    @Test
    @DisplayName("早退 G1: 三个工作日各早退 3 分 → 第 3 日记 1 次, 分钟照记 9")
    void earlyStreakCountsOnThirdDay() {
        MonthlyAgg agg = aggregate(List.of(punchDay(0, 0, 3), punchDay(1, 0, 3),
                punchDay(2, 0, 3)));
        assertThat(agg.earlyCount()).isEqualTo(1);
        assertThat(agg.earlyMinutes()).isEqualTo(9);
    }

    @Test
    @DisplayName("早退 G1: 单日早退 6 分 → 当日记 1 次")
    void singleDayEarlyOverThreshold() {
        MonthlyAgg agg = aggregate(List.of(punchDay(0, 0, 6)));
        assertThat(agg.earlyCount()).isEqualTo(1);
        assertThat(agg.earlyMinutes()).isEqualTo(6);
    }

    @Test
    @DisplayName("早退 G1: 2 分后次日请假 → 连击断, 0 次")
    void leaveBreaksEarlyStreak() {
        MonthlyAgg agg = aggregate(List.of(punchDay(0, 0, 2),
                leaveDay(1, AttendanceLeaveTypeEnum.PERSONAL, SHIFT_MINUTES)));
        assertThat(agg.earlyCount()).isZero();
    }

    @Test
    @DisplayName("早退 G1: 两个工作日各 2 分 → 0 次 (1–4 分需连击第 3 日才成记)")
    void twoDaysNotEnough() {
        assertThat(aggregate(List.of(punchDay(0, 0, 2), punchDay(1, 0, 2))).earlyCount()).isZero();
    }

    @Test
    @DisplayName("早退 G1: 3 分·6 分·3 分 → 1 次 (≥门槛当日成记并算断)")
    void thresholdDayCountsAndBreaks() {
        MonthlyAgg agg = aggregate(List.of(punchDay(0, 0, 3), punchDay(1, 0, 6),
                punchDay(2, 0, 3)));
        assertThat(agg.earlyCount()).isEqualTo(1);
        assertThat(agg.earlyMinutes()).isEqualTo(12);
    }

    @Test
    @DisplayName("早退 G1: 连续 6 个工作日各 1–4 分 → 2 次 (连击满 3 清零重数)")
    void sixDaysTwoCounts() {
        MonthlyAgg agg = aggregate(List.of(punchDay(0, 0, 3), punchDay(1, 0, 3),
                punchDay(2, 0, 3), punchDay(3, 0, 3), punchDay(4, 0, 3), punchDay(5, 0, 3)));
        assertThat(agg.earlyCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("对称性: 迟到/早退镜像输入 (分钟互换 + 缺对应侧卡) 计次一致")
    void lateEarlyMirrorSymmetry() {
        assertThat(aggregate(List.of(punchDay(0, 3, 0), punchDay(1, 3, 0), punchDay(2, 3, 0)))
                .lateCount())
                .isEqualTo(aggregate(List.of(punchDay(0, 0, 3), punchDay(1, 0, 3),
                        punchDay(2, 0, 3))).earlyCount());
        assertThat(aggregate(List.of(punchDay(0, 3, 0), punchDay(1, 7, 0))).lateCount())
                .isEqualTo(aggregate(List.of(punchDay(0, 0, 3), punchDay(1, 0, 7))).earlyCount());
        assertThat(aggregate(List.of(punchDay(0, 3, 0), missCardDay(1), punchDay(2, 3, 0)))
                .lateCount())
                .isEqualTo(aggregate(List.of(punchDay(0, 0, 3), missCardDay(1),
                        punchDay(2, 0, 3))).earlyCount());
    }

    @Test
    @DisplayName("同日迟到 + 早退各记 1 次 (G2), 两档状态机互不干扰")
    void sameDayBothCounted() {
        MonthlyAgg agg = aggregate(List.of(punchDay(0, 6, 6)));
        assertThat(agg.lateCount()).isEqualTo(1);
        assertThat(agg.earlyCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("守恒律: 实出勤 + 旷工 + 请假折天 = 应出勤 (整日粒度, 不含年假)")
    void conservationAcrossStatusBuckets() {
        AttendanceDailyEntity absent = punchDay(1, 0, 0);
        absent.setStatus(AttendanceDailyStatusEnum.ABSENT.code());
        List<AttendanceDailyEntity> days = List.of(
                punchDay(0, 0, 0), absent, missCardDay(2),
                leaveDay(3, AttendanceLeaveTypeEnum.PERSONAL, SHIFT_MINUTES),
                leaveDay(4, AttendanceLeaveTypeEnum.COMPENSATORY, SHIFT_MINUTES));
        MonthlyAgg agg = aggregate(days);
        assertThat(agg.shouldDays()).isEqualTo(5);
        assertThat(agg.attendDays().add(BigDecimal.valueOf(agg.absentDays())).add(agg.leaveDays()))
                .isEqualByComparingTo(BigDecimal.valueOf(agg.shouldDays()));
    }

    @Test
    @DisplayName("幂等: 同一批日结行聚合两次, 逐列相等 (纯函数无隐藏状态)")
    void aggregateIsIdempotent() {
        List<AttendanceDailyEntity> days = List.of(punchDay(0, 3, 0), punchDay(1, 0, 6),
                missCardDay(2), leaveDay(3, AttendanceLeaveTypeEnum.PERSONAL, SHIFT_MINUTES),
                leaveDay(4, AttendanceLeaveTypeEnum.ANNUAL, SHIFT_MINUTES));
        MonthlyAgg first = aggregate(days);
        MonthlyAgg second = aggregate(days);
        assertThat(second.shouldDays()).isEqualTo(first.shouldDays());
        assertThat(second.attendDays()).isEqualByComparingTo(first.attendDays());
        assertThat(second.lateCount()).isEqualTo(first.lateCount());
        assertThat(second.earlyCount()).isEqualTo(first.earlyCount());
        assertThat(second.missCardCount()).isEqualTo(first.missCardCount());
        assertThat(second.absentDays()).isEqualTo(first.absentDays());
        assertThat(second.leaveDays()).isEqualByComparingTo(first.leaveDays());
        assertThat(second.leaveMinutes()).isEqualTo(first.leaveMinutes());
        assertThat(second.leaveBreakdown()).hasSameSizeAs(first.leaveBreakdown());
    }

    @Test
    @DisplayName("包含关系: Σ假种 minutes = 总请假 min + 年假 min (年假只进 breakdown)")
    void breakdownMinutesSumEqualsLeavePlusAnnual() {
        List<AttendanceDailyEntity> days = List.of(
                leaveDay(0, AttendanceLeaveTypeEnum.PERSONAL, 240),
                leaveDay(1, AttendanceLeaveTypeEnum.SICK_SHORT, SHIFT_MINUTES / 2),
                leaveDay(2, AttendanceLeaveTypeEnum.ANNUAL, SHIFT_MINUTES),
                leaveDay(3, AttendanceLeaveTypeEnum.COMPENSATORY, SHIFT_MINUTES / 2));
        MonthlyAgg agg = aggregate(days);
        int annualMinutes = agg.leaveBreakdown().stream()
                .filter(r -> r.type() == AttendanceLeaveTypeEnum.ANNUAL.code())
                .mapToInt(AttendanceMonthlyAggSupport.LeaveBreakdownRow::minutes).sum();
        int breakdownMinutes = agg.leaveBreakdown().stream()
                .mapToInt(AttendanceMonthlyAggSupport.LeaveBreakdownRow::minutes).sum();
        assertThat(annualMinutes).isEqualTo(SHIFT_MINUTES);
        assertThat(breakdownMinutes).isEqualTo(agg.leaveMinutes() + annualMinutes);
    }

    @Test
    @DisplayName("连击语义: 每月 1 日清零 —— 跨月不继承, 单月内首次迟到即从零起数")
    void streakStartsFromZeroEachMonth() {
        // 上月末两天 3 分 (若跨月继承则本月首日即第 3 天); 本刀按月聚合, 本批只有本月 1 日起的一行
        assertThat(aggregate(List.of(punchDay(0, 3, 0))).lateCount()).isZero();
        assertThat(aggregate(List.of(punchDay(0, 3, 0), punchDay(1, 3, 0),
                punchDay(2, 3, 0))).lateCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("保密区迟到累计: 非连续 3 次 1–4 分 → 1 次 (中间准时日不断累计)")
    void confidentialAccumulatesAcrossNonConsecutiveDays() {
        MonthlyAgg agg = aggregateConfidential(List.of(punchDay(0, 3, 0), punchDay(1, 0, 0),
                punchDay(2, 3, 0), punchDay(3, 0, 0), punchDay(4, 3, 0)));
        assertThat(agg.lateCount()).isEqualTo(1);
        assertThat(agg.lateMinutes()).isEqualTo(9);
    }

    @Test
    @DisplayName("保密区迟到累计: 请假日/缺卡日不断累计")
    void confidentialAccumulatesAcrossLeaveAndMissCard() {
        MonthlyAgg agg = aggregateConfidential(List.of(punchDay(0, 3, 0),
                leaveDay(1, AttendanceLeaveTypeEnum.PERSONAL, SHIFT_MINUTES),
                punchDay(2, 3, 0), missCardDay(3), punchDay(4, 3, 0)));
        assertThat(agg.lateCount()).isEqualTo(1);
        assertThat(agg.lateMinutes()).isEqualTo(9);
    }

    @Test
    @DisplayName("保密区迟到累计: 仅 2 次为 0; 6 次 → 2 次 (满 3 清零重数)")
    void confidentialAccumulatesInGroupsOfThree() {
        assertThat(aggregateConfidential(List.of(punchDay(0, 3, 0), punchDay(1, 3, 0))).lateCount())
                .isZero();
        MonthlyAgg agg = aggregateConfidential(List.of(punchDay(0, 3, 0), punchDay(1, 0, 0),
                punchDay(2, 3, 0), punchDay(3, 0, 0), punchDay(4, 3, 0), punchDay(5, 0, 0),
                punchDay(6, 3, 0), punchDay(7, 0, 0), punchDay(8, 3, 0), punchDay(9, 0, 0),
                punchDay(10, 3, 0)));
        assertThat(agg.lateCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("保密区迟到累计: ≥5 分当日记 1 次且不清累计 (3·6·3·3 → 2 次)")
    void confidentialThresholdDayDoesNotResetAccumulation() {
        MonthlyAgg agg = aggregateConfidential(List.of(punchDay(0, 3, 0), punchDay(1, 6, 0),
                punchDay(2, 3, 0), punchDay(3, 3, 0)));
        assertThat(agg.lateCount()).isEqualTo(2);
        assertThat(agg.lateMinutes()).isEqualTo(15);
    }

    @Test
    @DisplayName("保密区早退仍按连续 3 个工作日规则 (非连续 3 次 → 0 次)")
    void confidentialEarlyLeavesKeepConsecutiveRule() {
        MonthlyAgg agg = aggregateConfidential(List.of(punchDay(0, 0, 3), punchDay(1, 0, 0),
                punchDay(2, 0, 3), punchDay(3, 0, 0), punchDay(4, 0, 3)));
        assertThat(agg.earlyCount()).isZero();
        assertThat(agg.earlyMinutes()).isEqualTo(9);
    }

    /** 小时假行 (V300: portion=3, 窗外按卡判 → 状态非 LEAVE; 1h=60min, 折天 60/450=0.133) */
    private static AttendanceDailyEntity hourLeaveDay(int offset, int late, int early, int minutes) {
        AttendanceDailyEntity d = punchDay(offset, late, early);
        d.setLeaveType(AttendanceLeaveTypeEnum.PERSONAL.code());
        d.setLeavePortion(3);
        d.setLeaveMinutes(minutes);
        return d;
    }

    @Test
    @DisplayName("小时假 V300: 实出勤 0.867 (1−折天 0.133) + leave_days 折天 0.133, 事假折天同值")
    void hourLeaveCountsAttendAndFraction() {
        MonthlyAgg agg = aggregate(List.of(hourLeaveDay(0, 0, 0, 60)));
        assertThat(agg.attendDays()).isEqualByComparingTo("0.867");
        assertThat(agg.leaveDays()).isEqualByComparingTo("0.133");
        assertThat(agg.personalLeaveDays()).isEqualByComparingTo("0.133");
        assertThat(agg.leaveMinutes()).isEqualTo(60);
        assertThat(agg.leaveBreakdown()).singleElement()
                .satisfies(r -> assertThat(r.days()).isEqualByComparingTo("0.133"));
    }

    @Test
    @DisplayName("小时假 V300: 窗外迟到照记 (G1 不 reset), 实出勤仍 0.867 折天")
    void hourLeaveLateStillCounts() {
        MonthlyAgg agg = aggregate(List.of(hourLeaveDay(0, 6, 0, 60)));
        assertThat(agg.attendDays()).isEqualByComparingTo("0.867");
        assertThat(agg.lateCount()).isEqualTo(1);
        assertThat(agg.lateMinutes()).isEqualTo(6);
        assertThat(agg.leaveDays()).isEqualByComparingTo("0.133");
    }

    @Test
    @DisplayName("小时假 V300: 与整天假混排 leave_days 累加 (1 + 0.133), 整天假仍断连击")
    void hourLeaveMixedWithFullLeave() {
        MonthlyAgg agg = aggregate(List.of(hourLeaveDay(0, 0, 0, 60),
                leaveDay(1, AttendanceLeaveTypeEnum.PERSONAL, SHIFT_MINUTES)));
        assertThat(agg.attendDays()).isEqualByComparingTo("0.867");
        assertThat(agg.leaveDays()).isEqualByComparingTo("1.133");
    }
}
