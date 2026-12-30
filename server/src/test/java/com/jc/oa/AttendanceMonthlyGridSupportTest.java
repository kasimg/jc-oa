package com.jc.oa;

import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyGridSupport;
import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 月报日格文案 (2026-11-09 符号换文字): 除正常 √ 外一律两字文案, 判定单源;
 * xlsx 导出与单人月明细日历小格同吃这一份。
 */
class AttendanceMonthlyGridSupportTest {

    private static AttendanceDailyEntity day(AttendanceDailyStatusEnum status) {
        AttendanceDailyEntity d = new AttendanceDailyEntity();
        d.setStatus(status.code());
        return d;
    }

    private static String markOf(AttendanceDailyEntity d) {
        return AttendanceMonthlyGridSupport.dayMark(d);
    }

    @Test
    void noRow_blank_normal_checkMark_absentAndMissCard_split() {
        assertThat(markOf(null)).isEmpty();
        assertThat(markOf(day(AttendanceDailyStatusEnum.NORMAL))).isEqualTo("√");
        assertThat(markOf(day(AttendanceDailyStatusEnum.ABSENT))).isEqualTo("旷工");
        assertThat(markOf(day(AttendanceDailyStatusEnum.MISS_CARD))).isEqualTo("缺卡");
    }

    @Test
    void lateAndEarly_split_sameDayBoth_combined() {
        AttendanceDailyEntity late = day(AttendanceDailyStatusEnum.NORMAL);
        late.setLateMinutes(3);
        assertThat(markOf(late)).isEqualTo("迟到");

        AttendanceDailyEntity early = day(AttendanceDailyStatusEnum.NORMAL);
        early.setEarlyMinutes(5);
        assertThat(markOf(early)).isEqualTo("早退");

        AttendanceDailyEntity both = day(AttendanceDailyStatusEnum.NORMAL);
        both.setLateMinutes(3);
        both.setEarlyMinutes(5);
        assertThat(markOf(both)).isEqualTo("迟退");
    }

    @Test
    void priority_leaveOverTrip_tripOverAbsent() {
        AttendanceDailyEntity trip = day(AttendanceDailyStatusEnum.ABSENT);
        trip.setTripMinutes(60);
        assertThat(markOf(trip)).isEqualTo("公差");

        trip.setLeaveFormId(1L);
        trip.setLeaveType(AttendanceLeaveTypeEnum.ANNUAL.code());
        assertThat(markOf(trip)).isEqualTo("年假");
    }

    @Test
    void leaveTypes_allTwoChars_disambiguated_unknownFallsBack() {
        Map<AttendanceLeaveTypeEnum, String> expected = Map.of(
                AttendanceLeaveTypeEnum.SICK_SHORT, "病假",
                AttendanceLeaveTypeEnum.COMPENSATORY, "调休",
                AttendanceLeaveTypeEnum.MATERNITY, "产假",
                AttendanceLeaveTypeEnum.PRENATAL, "产检",
                AttendanceLeaveTypeEnum.NON_ATTEND, "非勤");
        expected.forEach((type, text) -> assertThat(leaveMark(type.code())).isEqualTo(text));
        assertThat(Arrays.stream(AttendanceLeaveTypeEnum.values()).map(t -> leaveMark(t.code())))
                .allSatisfy(text -> assertThat(text).hasSize(2))
                .doesNotHaveDuplicates();
        assertThat(leaveMark(999)).isEqualTo("请假");
    }

    private static String leaveMark(int leaveType) {
        AttendanceDailyEntity d = day(AttendanceDailyStatusEnum.LEAVE);
        d.setLeaveFormId(1L);
        d.setLeaveType(leaveType);
        return markOf(d);
    }
}
