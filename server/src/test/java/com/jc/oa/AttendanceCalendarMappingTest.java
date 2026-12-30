package com.jc.oa;

import com.jc.oa.hros.attendance.dto.AttendanceDailyView;
import com.jc.oa.hros.attendance.dto.AttendancePunchView;
import com.jc.oa.hros.attendance.dto.AttendanceSelfCalendarDayView;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.mapping.AttendanceSelfCalendarMapping;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 月历日格装配纯函数单测 (边界: 工作班 / 休息班 / 无班次锚 / 无日结行 / 多段班时段词面)。
 * 判定口径与 AttendanceDailyWriteService.recalcOne 同构: 班次锚 null 或休息班 = 休。
 * (2026-12-16 并 main: 班次实体改 workStart/workEnd 单段模型, 多段段表退出, 多段用例随 AttendanceStageUtils 单段收敛删除;
 *  DailyView/PunchView 按主树 record 现行字段数重填。)
 */
class AttendanceCalendarMappingTest {

    private static final LocalDate DATE = LocalDate.of(2026, 10, 19);

    @Test
    void workShiftDayCarriesShiftTextAndDailyStatus() {
        AttendanceShiftEntity shift = shift("白班", 1, LocalTime.of(9, 0), LocalTime.of(18, 0));
        AttendanceDailyView daily = daily(2, "迟到");
        List<AttendancePunchView> punches = List.of(punch("2026-10-19 09:10:00"));

        AttendanceSelfCalendarDayView view = AttendanceSelfCalendarMapping.calendarDay(DATE, shift, daily, punches);

        assertThat(view.workDate()).isEqualTo("2026-10-19");
        assertThat(view.workday()).isTrue();
        assertThat(view.shiftName()).isEqualTo("白班");
        assertThat(view.shiftSpan()).isEqualTo("09:00~18:00");
        assertThat(view.status()).isEqualTo(2);
        assertThat(view.statusText()).isEqualTo("迟到");
        assertThat(view.punches()).isSameAs(punches);
    }

    @Test
    void restShiftDayIsRestButKeepsShiftNameForDisplay() {
        AttendanceShiftEntity shift = shift("休息", 2, LocalTime.of(0, 0), LocalTime.of(0, 1));

        AttendanceSelfCalendarDayView view = AttendanceSelfCalendarMapping.calendarDay(DATE, shift, null, List.of());

        assertThat(view.workday()).isFalse();
        assertThat(view.shiftName()).isEqualTo("休息");
        assertThat(view.status()).isNull();
        assertThat(view.statusText()).isEmpty();
        assertThat(view.punches()).isEmpty();
    }

    @Test
    void missingShiftAnchorMeansRestWithEmptyText() {
        AttendanceSelfCalendarDayView view = AttendanceSelfCalendarMapping.calendarDay(DATE, null, null, List.of());

        assertThat(view.workday()).isFalse();
        assertThat(view.shiftName()).isEmpty();
        assertThat(view.shiftSpan()).isEmpty();
        assertThat(view.status()).isNull();
        assertThat(view.statusText()).isEmpty();
    }

    // ---------- 小件 ----------

    private static AttendanceShiftEntity shift(String name, int shiftType, LocalTime start, LocalTime end) {
        AttendanceShiftEntity shift = new AttendanceShiftEntity();
        shift.setName(name);
        shift.setShiftType(shiftType);
        shift.setWorkStart(start);
        shift.setWorkEnd(end);
        return shift;
    }

    private static AttendanceDailyView daily(int status, String statusText) {
        return new AttendanceDailyView(1L, 7L, "员工甲", "2026-10-19", 3L, "组甲",
                status, statusText, 0, 0, "", "", null, 1, 0, 0, null, 0, 0, "");
    }

    private static AttendancePunchView punch(String punchedAt) {
        return new AttendancePunchView(5L, 7L, "员工甲", "2026-10-19", 1, "上班",
                1, 2, "门户自助", punchedAt);
    }
}
