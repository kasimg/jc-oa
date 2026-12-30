package com.jc.oa;

import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceProps;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyAggSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyAggSupport.MonthlyAgg;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 月报实出勤小数口径 (V332 任务计划-考勤月报实出勤小数-2026-12-22 §3.1):
 * 应出勤保持日历工作日数 (日结行数), 实出勤按实际到岗折天 —— 半天假另半天 0.5,
 * 小时假 1 − 请假折天; 守恒律 实出勤 + 旷工 + 请假折天 = 应出勤 (不含年假).
 * 标准班全天 450 min (09:00~18:00 午休 90 min); 2026-07-06 起为周一.
 */
class AttendanceMonthlyAttendFractionTest {

    private static final AttendanceProps PROPS = new AttendanceProps(BigDecimal.valueOf(8),
            5, 3, 480, 7, 1, BigDecimal.valueOf(5), BigDecimal.valueOf(3), 10, 20,
            BigDecimal.valueOf(2), BigDecimal.valueOf(3), BigDecimal.valueOf(4),
            BigDecimal.valueOf(30), 5, 200);

    private static final LocalDate MON = LocalDate.of(2026, 7, 6);
    private static final int SHIFT_MINUTES = 450;
    private static final int HALF_MINUTES = SHIFT_MINUTES / 2;

    private static MonthlyAgg aggregate(List<AttendanceDailyEntity> days) {
        return AttendanceMonthlyAggSupport.aggregate(days, PROPS);
    }

    /** 日结行骨架 (默认正常; 迟到/早退/缺卡/旷工按入参改状态) */
    private static AttendanceDailyEntity day(int offset, AttendanceDailyStatusEnum status) {
        AttendanceDailyEntity d = new AttendanceDailyEntity();
        d.setWorkDate(MON.plusDays(offset));
        d.setStatus(status.code());
        d.setShiftMinutes(SHIFT_MINUTES);
        return d;
    }

    /** 半天假行 (portion=2; status 由另半天打卡结果带入) */
    private static AttendanceDailyEntity halfLeaveDay(int offset, AttendanceDailyStatusEnum status,
            int lateMinutes) {
        AttendanceDailyEntity d = day(offset, status);
        d.setLeaveType(AttendanceLeaveTypeEnum.PERSONAL.code());
        d.setLeavePortion(AttendanceConstants.DAILY_PORTION_HALF);
        d.setLeaveMinutes(HALF_MINUTES);
        d.setLateMinutes(lateMinutes);
        return d;
    }

    /** 小时假行 (portion=3; 假分钟按入参折天) */
    private static AttendanceDailyEntity hourLeaveDay(int offset, AttendanceDailyStatusEnum status,
            int leaveMinutes, int lateMinutes) {
        AttendanceDailyEntity d = day(offset, status);
        d.setLeaveType(AttendanceLeaveTypeEnum.PERSONAL.code());
        d.setLeavePortion(AttendanceConstants.DAILY_PORTION_HOUR);
        d.setLeaveMinutes(leaveMinutes);
        d.setLateMinutes(lateMinutes);
        return d;
    }

    private static void assertConserved(MonthlyAgg agg) {
        assertThat(agg.attendDays().add(BigDecimal.valueOf(agg.absentDays())).add(agg.leaveDays()))
                .isEqualByComparingTo(BigDecimal.valueOf(agg.shouldDays()));
    }

    @Test
    @DisplayName("✓1 半天假: 23 工作日中一天下午请假 → 应出勤 23 / 实出勤 22.5 / 请假 0.5, 守恒")
    void halfDayLeaveConservesMonth() {
        List<AttendanceDailyEntity> days = new ArrayList<>();
        for (int i = 0; i < 23; i++) {
            days.add(i == 5 ? halfLeaveDay(i, AttendanceDailyStatusEnum.NORMAL, 0)
                    : day(i, AttendanceDailyStatusEnum.NORMAL));
        }
        MonthlyAgg agg = aggregate(days);
        assertThat(agg.shouldDays()).isEqualTo(23);
        assertThat(agg.attendDays()).isEqualByComparingTo("22.5");
        assertThat(agg.leaveDays()).isEqualByComparingTo("0.5");
        assertThat(agg.absentDays()).isZero();
        assertConserved(agg);
    }

    @Test
    @DisplayName("✓2 半天假另半天缺卡: 实出勤仍 0.5 + 请假 0.5 = 应出勤 1, 缺卡 1 次照记")
    void halfDayLeaveMissCardStillHalfAttend() {
        MonthlyAgg agg = aggregate(List.of(halfLeaveDay(0, AttendanceDailyStatusEnum.MISS_CARD, 0)));
        assertThat(agg.attendDays()).isEqualByComparingTo("0.5");
        assertThat(agg.leaveDays()).isEqualByComparingTo("0.5");
        assertThat(agg.missCardCount()).isEqualTo(1);
        assertThat(agg.absentDays()).isZero();
        assertConserved(agg);
    }

    @Test
    @DisplayName("✓3 半天假另半天迟到: 实出勤仍 0.5, 迟到 1 次 6 分照记")
    void halfDayLeaveLateStillHalfAttend() {
        MonthlyAgg agg = aggregate(List.of(halfLeaveDay(0, AttendanceDailyStatusEnum.LATE, 6)));
        assertThat(agg.attendDays()).isEqualByComparingTo("0.5");
        assertThat(agg.leaveDays()).isEqualByComparingTo("0.5");
        assertThat(agg.lateCount()).isEqualTo(1);
        assertThat(agg.lateMinutes()).isEqualTo(6);
        assertConserved(agg);
    }

    @Test
    @DisplayName("✓4 小时假 1h/450min: 实出勤 0.867 + 请假 0.133 = 应出勤 1")
    void hourLeaveOneHourConserves() {
        MonthlyAgg agg = aggregate(List.of(hourLeaveDay(0, AttendanceDailyStatusEnum.NORMAL, 60, 0)));
        assertThat(agg.attendDays()).isEqualByComparingTo("0.867");
        assertThat(agg.leaveDays()).isEqualByComparingTo("0.133");
        assertThat(agg.personalLeaveDays()).isEqualByComparingTo("0.133");
        assertThat(agg.leaveBreakdown()).singleElement()
                .satisfies(r -> assertThat(r.days()).isEqualByComparingTo("0.133"));
        assertConserved(agg);
    }

    @Test
    @DisplayName("✓5 小时假 4h/450min: 实出勤 0.467 + 请假 0.533 = 应出勤 1")
    void hourLeaveFourHoursConserves() {
        MonthlyAgg agg = aggregate(List.of(hourLeaveDay(0, AttendanceDailyStatusEnum.NORMAL, 240, 0)));
        assertThat(agg.attendDays()).isEqualByComparingTo("0.467");
        assertThat(agg.leaveDays()).isEqualByComparingTo("0.533");
        assertThat(agg.personalLeaveDays()).isEqualByComparingTo("0.533");
        assertConserved(agg);
    }

    @Test
    @DisplayName("✓6 两天各半天假: 应出勤 2 / 实出勤 1 / 请假 1, 守恒")
    void twoHalfDaysConserve() {
        MonthlyAgg agg = aggregate(List.of(
                halfLeaveDay(0, AttendanceDailyStatusEnum.NORMAL, 0),
                halfLeaveDay(1, AttendanceDailyStatusEnum.NORMAL, 0)));
        assertThat(agg.shouldDays()).isEqualTo(2);
        assertThat(agg.attendDays()).isEqualByComparingTo("1");
        assertThat(agg.leaveDays()).isEqualByComparingTo("1");
        assertConserved(agg);
    }

    @Test
    @DisplayName("✓7 小时假窗外迟到: 实出勤 0.867 照计, 迟到 1 次 6 分照记, 守恒")
    void hourLeaveLateStillConserves() {
        MonthlyAgg agg = aggregate(List.of(hourLeaveDay(0, AttendanceDailyStatusEnum.LATE, 60, 6)));
        assertThat(agg.attendDays()).isEqualByComparingTo("0.867");
        assertThat(agg.leaveDays()).isEqualByComparingTo("0.133");
        assertThat(agg.lateCount()).isEqualTo(1);
        assertThat(agg.lateMinutes()).isEqualTo(6);
        assertConserved(agg);
    }

    @Test
    @DisplayName("混合月守恒: 正常 1 + 半天 0.5 + 小时 0.867 + 旷工 0 + 整天假 0 = 应出勤 5")
    void mixedMonthConserves() {
        AttendanceDailyEntity absent = day(3, AttendanceDailyStatusEnum.ABSENT);
        AttendanceDailyEntity fullLeave = day(4, AttendanceDailyStatusEnum.LEAVE);
        fullLeave.setLeaveType(AttendanceLeaveTypeEnum.COMPENSATORY.code());
        fullLeave.setLeavePortion(AttendanceConstants.DAILY_PORTION_FULL);
        fullLeave.setLeaveMinutes(SHIFT_MINUTES);
        List<AttendanceDailyEntity> days = List.of(
                day(0, AttendanceDailyStatusEnum.NORMAL),
                halfLeaveDay(1, AttendanceDailyStatusEnum.NORMAL, 0),
                hourLeaveDay(2, AttendanceDailyStatusEnum.NORMAL, 60, 0),
                absent, fullLeave);
        MonthlyAgg agg = aggregate(days);
        assertThat(agg.shouldDays()).isEqualTo(5);
        assertThat(agg.attendDays()).isEqualByComparingTo("2.367");
        assertThat(agg.absentDays()).isEqualTo(1);
        assertThat(agg.leaveDays()).isEqualByComparingTo("1.633");
        assertConserved(agg);
    }
}