package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.attendance.dto.AttendanceDailyView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyDetailView;
import com.jc.oa.hros.attendance.dto.AttendancePunchView;
import com.jc.oa.hros.attendance.dto.AttendanceSelfCalendarDayView;
import com.jc.oa.hros.attendance.dto.AttendanceSelfCalendarView;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendanceScheduleEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceScheduleMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceSelfCalendarMapping;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 门户自助月打卡日历读服务 (GET /api/attendance/self/calendar):
 * 月汇总行 + 当月日结行 + 当月打卡流水按归属日分组 + 逐日应上班次锚 → 日格装配。
 * 聚合口径与 /api/attendance/self/monthly 同源 —— 月汇总/日结行直接复用
 * {@link AttendanceMonthlyQueryService#monthlyDetail} 不另写汇总逻辑〔任务计划定案〕;
 * 逐日班次锚与日结引擎 shiftFor 同构 (排班制组 = 排班矩阵行班次; 固定制组 = 组级特殊日期
 * &gt; 全局节假日 &gt; 工作日位图 + 挂接班次), 保证日历「应上」格与考勤台账不打架。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class AttendanceSelfCalendarQueryService {

    private final AttendanceQueryService queryService;
    private final AttendanceMonthlyQueryService monthlyQueryService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceScheduleMapper scheduleMapper;
    private final AttendanceSelfMonthValidator monthValidator;

    /** 本人某月打卡日历: month 空 = 本月 (OaTime 东八区), 非法格式 ATT-1116;
     *  月行严闸与 /self/monthly 同回 (年 ATT-1035 / 月 ATT-1036 / 无月行 ATT-1037) */
    public AttendanceSelfCalendarView selfCalendar(String rawMonth) {
        YearMonth ym = monthValidator.resolveMonth(rawMonth);
        Long employeeId = queryService.selfEmployeeId();
        AttendanceMonthlyDetailView detail = monthlyQueryService.monthlyDetail(
                String.valueOf(employeeId), String.valueOf(ym.getYear()),
                String.valueOf(ym.getMonthValue()));
        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();
        AttendanceGroupEntity group = groupOf(employeeId);
        Map<LocalDate, Long> scheduleShiftIds = scheduleShiftIds(group, employeeId, from, to);
        Map<String, AttendanceDailyView> dailyByDate = queryService
                .dailyPage(employeeId, null, from.toString(), to.toString(), 1,
                        OaConstants.PAGE_MAX_SIZE).rows().stream()
                .collect(Collectors.toMap(AttendanceDailyView::workDate, d -> d, (a, b) -> a));
        Map<String, List<AttendancePunchView>> punchesByDate = punchesByDate(employeeId, from, to);
        List<AttendanceSelfCalendarDayView> days = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            days.add(AttendanceSelfCalendarMapping.calendarDay(date, shiftFor(group, scheduleShiftIds, date),
                    dailyByDate.get(date.toString()),
                    punchesByDate.getOrDefault(date.toString(), List.of())));
        }
        return new AttendanceSelfCalendarView(detail.monthly(), days);
    }

    /** 本人现组行 (未挂组折 null —— 全月休格, 与自助总览未挂组口径一致) */
    private AttendanceGroupEntity groupOf(Long employeeId) {
        AttendanceGroupMemberEntity member = queryService.memberOfEmployee(employeeId);
        return member == null ? null : queryService.findGroupOrNull(member.getGroupId());
    }

    /**
     * 排班制组的当月排班锚 (日 → 班次 id); 非排班制组 / 未挂组返回空 Map (固定制走日历判定)。
     * 只取 id 不解析班次行 —— 班次由 {@link #shiftFor} 逐日经日历服务反查 (引擎同款,
     * 指向已删班次折 null = 当日休)。
     */
    private Map<LocalDate, Long> scheduleShiftIds(AttendanceGroupEntity group, Long employeeId,
            LocalDate from, LocalDate to) {
        if (group == null || !Integer.valueOf(AttendanceGroupTypeEnum.SCHEDULED.code())
                .equals(group.getAttendanceType())) {
            return Map.of();
        }
        return scheduleMapper.selectList(Wrappers.<AttendanceScheduleEntity>lambdaQuery()
                        .eq(AttendanceScheduleEntity::getEmployeeId, employeeId)
                        .ge(AttendanceScheduleEntity::getWorkDate, from)
                        .le(AttendanceScheduleEntity::getWorkDate, to)).stream()
                .collect(Collectors.toMap(AttendanceScheduleEntity::getWorkDate,
                        AttendanceScheduleEntity::getShiftId, (a, b) -> a));
    }

    /** 逐日班次锚 (日结引擎 shiftFor 同构二分): 排班制 = 排班矩阵行班次 (无排班日 = 休);
     *  固定制 = 日历判定 (特殊日期 &gt; 节假日 &gt; 位图) 后取挂接班次 */
    private AttendanceShiftEntity shiftFor(AttendanceGroupEntity group,
            Map<LocalDate, Long> scheduleShiftIds, LocalDate date) {
        if (group == null) {
            return null;
        }
        if (Integer.valueOf(AttendanceGroupTypeEnum.SCHEDULED.code())
                .equals(group.getAttendanceType())) {
            Long shiftId = scheduleShiftIds.get(date);
            return shiftId == null ? null : calendarService.shiftById(shiftId);
        }
        if (!calendarService.isWorkday(group, date)) {
            return null;
        }
        return calendarService.shiftOf(group);
    }

    /**
     * 当月打卡流水按归属日分组 (key = yyyy-MM-dd, 值 = 当日卡时刻升序)。
     * 复用 punchPage 单查 (月份 ≤31 天 × 班段上限 3 段 × 2 卡 = 186 &lt; PAGE_MAX_SIZE 一页兜住;
     * 作废卡 MP 逻辑删自动过滤, 不手工拼 deleted 条件)。punchPage 全局时刻倒序, 日格内翻正。
     */
    private Map<String, List<AttendancePunchView>> punchesByDate(Long employeeId, LocalDate from,
            LocalDate to) {
        Map<String, List<AttendancePunchView>> grouped = queryService
                .punchPage(employeeId, from.toString(), to.toString(),
                        1, OaConstants.PAGE_MAX_SIZE).rows().stream()
                .collect(Collectors.groupingBy(AttendancePunchView::workDate));
        grouped.values().forEach(list -> list.sort(Comparator.comparing(AttendancePunchView::punchedAt)));
        return grouped;
    }
}
