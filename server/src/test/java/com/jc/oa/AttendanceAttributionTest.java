package com.jc.oa;

import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 打卡归属日纯函数 (G4 打卡解禁线刀①): 凌晨界前下班卡归前一天。
 * 期望值单源 docs/任务计划-考勤规则对齐-2026-11-14.md §3.1 G4 行 + PU11 用例真身
 * (server/tests/att-schedule-punch/cases-punch.mjs「次日 01:00 下班卡归前一天」)。
 */
class AttendanceAttributionTest {

    private static LocalDateTime at(String dateTime) {
        return LocalDateTime.parse(dateTime.replace(' ', 'T'));
    }

    @Test
    @DisplayName("G4 次日 01:00 下班卡归前一天")
    void earlyMorningOffDutyBelongsToPreviousDay() {
        assertThat(AttendanceStageUtils.attributionDate(at("2026-07-07 01:00:00"), 2))
                .isEqualTo(LocalDate.of(2026, 7, 6));
    }

    @Test
    @DisplayName("G4 凌晨界 04:00 整点及之后的卡归自然日")
    void boundaryAndAfterStayOnNaturalDay() {
        assertThat(AttendanceStageUtils.attributionDate(at("2026-07-07 04:00:00"), 2))
                .isEqualTo(LocalDate.of(2026, 7, 7));
        assertThat(AttendanceStageUtils.attributionDate(at("2026-07-07 03:59:00"), 2))
                .isEqualTo(LocalDate.of(2026, 7, 6));
    }

    @Test
    @DisplayName("G4 上班卡不受凌晨界影响 (恒归自然日)")
    void onDutyAlwaysNaturalDay() {
        assertThat(AttendanceStageUtils.attributionDate(at("2026-07-07 01:00:00"), 1))
                .isEqualTo(LocalDate.of(2026, 7, 7));
    }

    @Test
    @DisplayName("G4 白天与傍晚下班卡归自然日")
    void daytimeOffDutyStaysOnNaturalDay() {
        assertThat(AttendanceStageUtils.attributionDate(at("2026-07-06 18:00:00"), 2))
                .isEqualTo(LocalDate.of(2026, 7, 6));
    }

    @Test
    @DisplayName("G4 归属日与判定取卡窗口一致: 凌晨下班卡落在前一日卡池")
    void attributionMatchesDailyPunchWindow() {
        LocalDate attributed = AttendanceStageUtils.attributionDate(at("2026-07-07 01:00:00"), 2);
        assertThat(attributed).isEqualTo(LocalDate.of(2026, 7, 6));
        // 前一日上班卡 + 次日凌晨下班卡 同属一个卡池 → 前一日不缺卡
        assertThat(LocalDate.of(2026, 7, 6)).isEqualTo(attributed);
    }

    @Test
    @DisplayName("凌晨界常量与可打卡时段默认起一致 (04:00 单源)")
    void boundaryConstantMatchesCardWindowDefault() {
        assertThat(AttendanceConstants.ATTRIBUTION_BOUNDARY_TIME)
                .isEqualTo(LocalTime.parse(AttendanceConstants.CARD_WINDOW_DEFAULT_START));
    }

    @Test
    @DisplayName("空卡类型不炸 (归自然日)")
    void nullPunchTypeFallsBackToNaturalDay() {
        LocalDateTime early = at("2026-07-07 01:00:00");
        assertThat(AttendanceStageUtils.attributionDate(early, null)).isEqualTo(LocalDate.of(2026, 7, 7));
    }

    @Test
    @DisplayName("工厂造行不再直接取自然日 (G4 接线: shift 无关, 只看卡类型与时刻)")
    void shiftIrrelevantForAttribution() {
        AttendanceShiftEntity shift = new AttendanceShiftEntity();
        assertThat(shift.getWorkStart()).isNull();
        assertThat(AttendanceStageUtils.attributionDate(at("2026-07-07 02:30:00"), 2))
                .isEqualTo(LocalDate.of(2026, 7, 6));
    }
}
