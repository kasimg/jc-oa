package com.jc.oa.hros.attendance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceScheduleMapper;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 考勤组成员与应出勤天数批查考勤组单测 (工单 08): 消除循环内 selectById N+1。
 */
class AttendanceGroupBatchLookupTest {

    private static AttendanceGroupMemberEntity member(long employeeId, long groupId) {
        AttendanceGroupMemberEntity m = new AttendanceGroupMemberEntity();
        m.setEmployeeId(employeeId);
        m.setGroupId(groupId);
        return m;
    }

    private static AttendanceGroupEntity group(long id, int attendanceType) {
        AttendanceGroupEntity g = new AttendanceGroupEntity();
        g.setId(id);
        g.setAttendanceType(attendanceType);
        return g;
    }

    @Test
    @DisplayName("AttendanceReportCalendarQuery.members 按去重 groupId 一次性 selectBatchIds 查组")
    @SuppressWarnings("unchecked")
    void reportCalendarQueryBatchesGroupLookup() {
        AttendanceGroupMemberMapper memberMapper = mock(AttendanceGroupMemberMapper.class);
        AttendanceGroupMapper groupMapper = mock(AttendanceGroupMapper.class);
        AttendanceScheduleMapper scheduleMapper = mock(AttendanceScheduleMapper.class);
        AttendanceEmployeeRefMapper employeeRefMapper = mock(AttendanceEmployeeRefMapper.class);
        AttendanceApprovalRefMapper approvalRefMapper = mock(AttendanceApprovalRefMapper.class);
        AttendanceCalendarService calendarService = mock(AttendanceCalendarService.class);
        AttendancePeriodService periodService = mock(AttendancePeriodService.class);
        when(periodService.ofGroup(any(), any(YearMonth.class))).thenAnswer(inv -> {
            YearMonth label = inv.getArgument(1);
            return new AttendancePeriodService.PeriodWindow(label, label.atDay(1),
                    label.atEndOfMonth(), false);
        });

        when(employeeRefMapper.employeeBaseRows()).thenReturn(List.of(
                new AttendanceEmployeeRefMapper.EmployeeBaseRow(1L, "甲", null, 1, 11L, LocalDate.of(2025, 1, 1)),
                new AttendanceEmployeeRefMapper.EmployeeBaseRow(2L, "乙", null, 1, 12L, LocalDate.of(2025, 1, 1)),
                new AttendanceEmployeeRefMapper.EmployeeBaseRow(3L, "丙", null, 1, 13L, LocalDate.of(2025, 1, 1))));
        when(memberMapper.selectList(any())).thenReturn(List.of(
                member(1L, 100L), member(2L, 100L), member(3L, 200L)));
        when(groupMapper.selectBatchIds(any())).thenReturn(List.of(group(100L, 1), group(200L, 2)));

        AttendanceReportCalendarQuery query = new AttendanceReportCalendarQuery(
                memberMapper, groupMapper, scheduleMapper, employeeRefMapper, approvalRefMapper,
                calendarService, periodService);
        List<AttendanceReportCalendarQuery.MemberRow> rows = query.members();

        assertThat(rows).hasSize(3);
        ArgumentCaptor<Collection<Long>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(groupMapper, times(1)).selectBatchIds(captor.capture());
        assertThat(captor.getValue()).containsExactlyInAnyOrderElementsOf(Set.of(100L, 200L));
        verify(groupMapper, never()).selectById(any());
    }

    @Test
    @DisplayName("AttendanceShouldDaysQuery.shouldDaysOfMonth 按去重 groupId 一次性 selectBatchIds 查组")
    @SuppressWarnings("unchecked")
    void shouldDaysQueryBatchesGroupLookup() {
        AttendanceGroupMemberMapper memberMapper = mock(AttendanceGroupMemberMapper.class);
        AttendanceGroupMapper groupMapper = mock(AttendanceGroupMapper.class);
        AttendanceCalendarService calendarService = mock(AttendanceCalendarService.class);
        AttendancePeriodService periodService = mock(AttendancePeriodService.class);
        when(periodService.ofGroup(any(), any(YearMonth.class))).thenAnswer(inv -> {
            YearMonth label = inv.getArgument(1);
            return new AttendancePeriodService.PeriodWindow(label, label.atDay(1),
                    label.atEndOfMonth(), false);
        });

        when(memberMapper.selectList(any())).thenReturn(List.of(
                member(1L, 100L), member(2L, 100L), member(3L, 200L)));
        when(groupMapper.selectBatchIds(any())).thenReturn(List.of(group(100L, 1), group(200L, 1)));
        when(calendarService.workShiftFor(any(), any(Long.class), any())).thenReturn(null);

        AttendanceShouldDaysQuery query = new AttendanceShouldDaysQuery(
                memberMapper, groupMapper, calendarService, periodService);
        LocalDate start = LocalDate.of(2026, 3, 1);
        List<AttendanceShouldDaysQuery.ShouldDaysRow> rows = query.shouldDaysOfMonth(start, start);

        assertThat(rows).hasSize(3);
        ArgumentCaptor<Collection<Long>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(groupMapper, times(1)).selectBatchIds(captor.capture());
        assertThat(captor.getValue()).containsExactlyInAnyOrderElementsOf(Set.of(100L, 200L));
        verify(groupMapper, never()).selectById(any());
    }
}
