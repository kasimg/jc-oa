package com.jc.oa.hros.attendance.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 加班按打卡计时纯函数单测 (打卡解禁线刀②补遗, 刀① 裁决题 2 落地):
 * 次日凌晨下班卡 (归属日凌晨界 04:00 前, work_date = 前一天) 的加班分钟不再算成 0 ——
 * 与 {@link com.jc.oa.hros.attendance.util.AttendanceStageUtils#earlyMinutes} 早退折算同源缺陷。
 * 纯 JUnit, 不起 Spring。
 */
class AttendanceOvertimeSupportTest {

    /** 标准班: 09:00–18:00 + 午休 12:00–13:30 */
    private static AttendanceShiftEntity stdShift() {
        AttendanceShiftEntity shift = new AttendanceShiftEntity();
        shift.setWorkStart(LocalTime.of(9, 0));
        shift.setWorkEnd(LocalTime.of(18, 0));
        shift.setRestStart(LocalTime.of(12, 0));
        shift.setRestEnd(LocalTime.of(13, 30));
        return shift;
    }

    /** D 日 09:00 上班卡 + D+1 01:00 下班卡 (两张卡 work_date 均归 D) */
    private static final LocalDateTime ON_D = LocalDateTime.of(2026, 8, 4, 9, 0);
    private static final LocalDateTime OFF_NEXT_DAY_1AM = LocalDateTime.of(2026, 8, 5, 1, 0);

    @Test
    @DisplayName("OT-MR01 工作日: 次日 01:00 下班卡按「申请开始 → 申请止」计, 不是 0")
    void workdayCrossDayOffCardCounts() {
        // 申请 18:00–21:00; 实际下班到次日 01:00, 封顶在申请止 21:00 → 180 分钟
        int minutes = AttendanceOvertimeSupport.minutes(true, stdShift(),
                LocalTime.of(18, 0), LocalTime.of(21, 0), ON_D, OFF_NEXT_DAY_1AM);
        assertThat(minutes).as("18:00→21:00 封顶 = 180 分钟").isEqualTo(180);
    }

    @Test
    @DisplayName("OT-MR02 工作日回归守卫: 次日卡晚于申请止时按申请止封顶, 不返回负数或 0")
    void workdayCrossDayCappedNotZero() {
        // 申请 18:00–23:00; 次日 01:00 下班 → 封顶 23:00 = 300 分钟
        int capped = AttendanceOvertimeSupport.minutes(true, stdShift(),
                LocalTime.of(18, 0), LocalTime.of(23, 0), ON_D, OFF_NEXT_DAY_1AM);
        assertThat(capped).as("18:00→23:00 = 300 分钟且非负").isEqualTo(300);
        // 同日卡早于申请开始 → 仍 0 (语义不变)
        int none = AttendanceOvertimeSupport.minutes(true, stdShift(),
                LocalTime.of(18, 0), LocalTime.of(21, 0), ON_D,
                LocalDateTime.of(2026, 8, 4, 17, 0));
        assertThat(none).as("申请开始前的当日下班卡 → 0").isZero();
    }

    @Test
    @DisplayName("OT-MR03 休息日: 次日 01:00 下班卡与申请时段交集正确, 午休照折")
    void restDayCrossDayOffCardIntersects() {
        // 申请 09:00–23:59; 实际 09:00 → 次日 01:00 (封顶 23:59) = 899 分钟, 午休 90 → 809
        int minutes = AttendanceOvertimeSupport.minutes(false, stdShift(),
                LocalTime.of(9, 0), LocalTime.of(23, 59), ON_D, OFF_NEXT_DAY_1AM);
        assertThat(minutes).as("09:00→23:59 交集 899 分钟 − 午休 90 = 809").isEqualTo(809);
    }

    @Test
    @DisplayName("OT-MR04 同日口径不回归: 卡早于申请止按卡算, 上班卡晚于申请开始按上班卡算")
    void sameDayBehaviourUnchanged() {
        assertThat(AttendanceOvertimeSupport.minutes(true, stdShift(),
                LocalTime.of(18, 0), LocalTime.of(21, 0), ON_D,
                LocalDateTime.of(2026, 8, 4, 20, 0)))
                .as("同日 20:00 卡 → 120 分钟").isEqualTo(120);
        assertThat(AttendanceOvertimeSupport.minutes(false, stdShift(),
                LocalTime.of(9, 0), LocalTime.of(19, 0),
                LocalDateTime.of(2026, 8, 4, 9, 30), LocalDateTime.of(2026, 8, 4, 19, 0)))
                .as("休息日 09:30→19:00 − 午休 90 = 480").isEqualTo(480);
    }

    @Test
    @DisplayName("OT-MR05 既有短路保留: 缺时刻/缺下班卡/end 不晚于 start/休息日缺上班卡 → 0")
    void shortCircuitsPreserved() {
        assertThat(AttendanceOvertimeSupport.minutes(true, stdShift(), null,
                LocalTime.of(21, 0), ON_D, OFF_NEXT_DAY_1AM)).isZero();
        assertThat(AttendanceOvertimeSupport.minutes(true, stdShift(),
                LocalTime.of(18, 0), LocalTime.of(21, 0), ON_D, null)).as("无下班卡不入账").isZero();
        assertThat(AttendanceOvertimeSupport.minutes(true, stdShift(),
                LocalTime.of(21, 0), LocalTime.of(18, 0), ON_D, OFF_NEXT_DAY_1AM))
                .as("end 不晚于 start").isZero();
        assertThat(AttendanceOvertimeSupport.minutes(false, stdShift(),
                LocalTime.of(9, 0), LocalTime.of(21, 0), null, OFF_NEXT_DAY_1AM))
                .as("休息日缺上班卡").isZero();
    }
}
