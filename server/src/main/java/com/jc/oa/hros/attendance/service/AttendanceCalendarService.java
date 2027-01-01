package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceScheduleConstants;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupSpecialDayEntity;
import com.jc.oa.hros.attendance.entity.AttendanceHolidayEntity;
import com.jc.oa.hros.attendance.entity.AttendanceScheduleEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendanceShiftTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupSpecialDayMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceHolidayMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceScheduleMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceShiftMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.attendance.util.AttendanceLeaveUtils;
import com.jc.oa.hros.attendance.util.AttendanceShiftMinutesUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤工作日历服务 (V144 刀1): 日结/门户自助共用的「这天上班吗 + 班次是什么」单源。
 * 判定优先级: 组级特殊日期 (1无需打卡/2需打卡) &gt; 全局节假日 (1休/2班)
 * &gt; 工作日位图 (biweekly=TRUE 按周序锚交替 workdays/workdays2)。
 * 只依赖本域 mapper (低层 bean, 防环: 不得反向注入 QueryService 系)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceCalendarService {

    /** 双周周序锚 (周一; AttendanceConstants.BIWEEKLY_EPOCH_TEXT 单源) */
    private static final LocalDate BIWEEKLY_EPOCH =
            OaTime.parseDate(AttendanceConstants.BIWEEKLY_EPOCH_TEXT);

    private final AttendanceShiftMapper shiftMapper;
    private final AttendanceHolidayMapper holidayMapper;
    private final AttendanceGroupSpecialDayMapper specialDayMapper;
    private final AttendanceScheduleMapper scheduleMapper;

    /** 当日是否出勤日 (特殊日期 &gt; 节假日 &gt; 位图; 三层逐级判定) */
    @Transactional(readOnly = true)
    public boolean isWorkday(AttendanceGroupEntity group, LocalDate date) {
        AttendanceGroupSpecialDayEntity special = specialDay(group.getId(), date);
        if (special != null) {
            return special.getDayType() != null
                    && special.getDayType() == AttendanceConstants.SPECIAL_DAY_WORK;
        }
        AttendanceHolidayEntity holiday = holiday(date);
        if (holiday != null) {
            return holiday.getDayType() != null
                    && holiday.getDayType() == AttendanceConstants.HOLIDAY_WORK;
        }
        return AttendanceMapping.isWorkday(bitmapFor(group, date), date);
    }

    /** 出勤判定用工作日位图 (双周模式按周序锚交替; 非双周恒本周位图) */
    @Transactional(readOnly = true)
    public Integer bitmapFor(AttendanceGroupEntity group, LocalDate date) {
        if (!Boolean.TRUE.equals(group.getBiweekly())) {
            return group.getWorkdays();
        }
        boolean firstWeek = weekParity(date) == 0;
        if (firstWeek || group.getWorkdays2() == null) {
            return group.getWorkdays();
        }
        return group.getWorkdays2();
    }

    /** 组挂接班次行 (未挂/已删折 null; 调用方按语义闸或清行) */
    @Transactional(readOnly = true)
    public AttendanceShiftEntity shiftOf(AttendanceGroupEntity group) {
        return group == null || group.getShiftId() == null ? null
                : shiftMapper.selectById(group.getShiftId());
    }

    /** 班次行 by id (可空语义; 日结/读面共用) */
    @Transactional(readOnly = true)
    public AttendanceShiftEntity shiftById(Long shiftId) {
        return shiftId == null ? null : shiftMapper.selectById(shiftId);
    }

    /**
     * 唯一休息班 (排班休位/导入「休息」落显式休息行用): 未删休息班唯一即取;
     * 多个时取名称精确「休息」或「休息班」的唯一一个; 仍不唯一或一个都没有 = null。
     */
    @Transactional(readOnly = true)
    public AttendanceShiftEntity restShiftOrNull() {
        List<AttendanceShiftEntity> rests = shiftMapper.selectList(
                Wrappers.<AttendanceShiftEntity>lambdaQuery()
                        .eq(AttendanceShiftEntity::getShiftType,
                                AttendanceShiftTypeEnum.REST.code())
                        .orderByAsc(AttendanceShiftEntity::getId));
        if (rests.size() == 1) {
            return rests.get(0);
        }
        if (rests.size() > 1) {
            List<AttendanceShiftEntity> named = rests.stream()
                    .filter(s -> s.getName() != null
                            && (AttendanceScheduleConstants.REST_SHIFT_NAMES.contains(s.getName().trim())))
                    .toList();
            return named.size() == 1 ? named.get(0) : null;
        }
        return null;
    }

    /**
     * 员工×日期班次锚 (V186 自日结搬公单源): 排班制组 = 排班矩阵行班次 (无排班日折 null,
     * 位图/节假日不再消费 —— 排班即真相); 固定制组 = 挂接班次 + 日历判定
     * (特殊日期 &gt; 节假日 &gt; 位图)。非出勤日折 null, 调用方按语义清行/折休。
     * App 打卡总览 (CheckinQueryService) 同消费本锚, 与日结判定同源。
     */
    @Transactional(readOnly = true)
    public AttendanceShiftEntity shiftFor(AttendanceGroupEntity group, Long employeeId,
            LocalDate date) {
        if (Integer.valueOf(AttendanceGroupTypeEnum.SCHEDULED.code())
                .equals(group.getAttendanceType())) {
            AttendanceScheduleEntity row = scheduleMapper.selectOne(
                    Wrappers.<AttendanceScheduleEntity>lambdaQuery()
                            .eq(AttendanceScheduleEntity::getEmployeeId, employeeId)
                            .eq(AttendanceScheduleEntity::getWorkDate, date)
                            .last(OaConstants.SQL_LIMIT_ONE));
            return row == null ? null : shiftById(row.getShiftId());
        }
        if (!isWorkday(group, date)) {
            return null;
        }
        return shiftOf(group);
    }

    /** 当天出勤班次 (shiftFor 再滤休息班; 非出勤日/休息班/无排班折 null) —— 日结、请假折天、门户总览同源 */
    @Transactional(readOnly = true)
    public AttendanceShiftEntity workShiftFor(AttendanceGroupEntity group, Long employeeId,
            LocalDate date) {
        AttendanceShiftEntity shift = shiftFor(group, employeeId, date);
        boolean rest = shift != null
                && Integer.valueOf(AttendanceShiftTypeEnum.REST.code()).equals(shift.getShiftType());
        return rest ? null : shift;
    }

    /**
     * 打卡锚 (卡窗闸 + 班段推导; 2026-11-01 缺陷 F3): 与日结同锚取当天班次 —— 排班员工按当天
     * 排班、固定员工按日历; 当天无班 (休息日/无排班) 退回组挂接班次, 保持既有卡窗口径。组缺折 null。
     */
    @Transactional(readOnly = true)
    public AttendanceShiftEntity punchShiftFor(AttendanceGroupEntity group, Long employeeId,
            LocalDate date) {
        if (group == null) {
            return null;
        }
        AttendanceShiftEntity shift = shiftFor(group, employeeId, date);
        return shift != null ? shift : shiftOf(group);
    }

    /** 请假区间精算行 (刀B 2026-11-06): 一次循环出 days/minutes/capacity/restDays 四值单源 */
    public record LeaveCalc(BigDecimal days, int minutes, int capacityMinutes, int restDays) {
    }

    /**
     * 请假扣减天数 (2026-11-01 缺陷 F2/F5): 区间逐日判是否计请假天, 计则整天记 1、半天档边界日
     * 记 0.5 (AttendanceLeaveUtils.dayFraction 单源); 休息日/节假日不计 —— 与班次时长无关。
     */
    @Transactional(readOnly = true)
    public BigDecimal leaveDays(AttendanceGroupEntity group, Long employeeId, LocalDate start,
            LocalDate end, Integer startSlot, Integer endSlot) {
        return leaveCalc(group, employeeId, start, end, startSlot, endSlot).days();
    }

    /**
     * 请假扣减分钟 (V201 A2/A3 班次派生, 调休假分钟账用): 区间逐出勤日 Σ 当日班次 全天/上午/下午 min
     * (排班制未排班日退回组挂接班次); 休息日/节假日不计。单日 ext.hours 由调用方直接换算不走本口。
     */
    @Transactional(readOnly = true)
    public int leaveMinutes(AttendanceGroupEntity group, Long employeeId, LocalDate start,
            LocalDate end, Integer startSlot, Integer endSlot) {
        return leaveCalc(group, employeeId, start, end, startSlot, endSlot).minutes();
    }

    /**
     * 请假区间精算 (刀B B1 单源, 发起折算/预检/试算/回写扣减/余额展示同一算法): 逐日 countsAsLeaveDay
     * 判定 + 当日班次派生 —— days 整天 1/半天 0.5, minutes 半天档按实际上/下午段, capacityMinutes =
     * 出勤日全天分钟 (不折半档, 小时容量闸用), restDays 非出勤日数。排班制未排班日退回组挂接班次。
     */
    @Transactional(readOnly = true)
    public LeaveCalc leaveCalc(AttendanceGroupEntity group, Long employeeId, LocalDate start,
            LocalDate end, Integer startSlot, Integer endSlot) {
        BigDecimal days = BigDecimal.ZERO;
        int minutes = 0;
        int capacityMinutes = 0;
        int restDays = 0;
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            if (!countsAsLeaveDay(group, employeeId, date)) {
                restDays++;
                continue;
            }
            days = days.add(AttendanceLeaveUtils.dayFraction(date, start, end, startSlot, endSlot));
            AttendanceShiftEntity shift = workShiftFor(group, employeeId, date);
            AttendanceShiftEntity effective = shift == null ? shiftOf(group) : shift;
            minutes += AttendanceShiftMinutesUtils.leaveMinutesOf(effective, date, start, end,
                    startSlot, endSlot);
            capacityMinutes += AttendanceShiftMinutesUtils.fullDayMinutes(effective);
        }
        return new LeaveCalc(days, minutes, capacityMinutes, restDays);
    }

    /**
     * 该日是否计请假天: 当天有出勤班次即计; 排班制员工该日从未排过班 (提前请未来的假常见)
     * 退回组日历判定 (特殊日期 &gt; 节假日 &gt; 位图), 防「还没排班 = 0 天」白休;
     * 排过又被清成休息 (含手动清班) 的日子不计。
     */
    private boolean countsAsLeaveDay(AttendanceGroupEntity group, Long employeeId, LocalDate date) {
        if (workShiftFor(group, employeeId, date) != null) {
            return true;
        }
        return Integer.valueOf(AttendanceGroupTypeEnum.SCHEDULED.code()).equals(group.getAttendanceType())
                && scheduleMapper.latestSource(employeeId, date) == null
                && isWorkday(group, date);
    }

    /** 组行批挂班次 (V144: shift_id 去重取班次行; 未挂/已删折缺; List 出参合规, 调用方自折) */
    public List<AttendanceShiftEntity> shiftsOfGroups(List<AttendanceGroupEntity> groups) {
        return groups.stream()
                .map(AttendanceGroupEntity::getShiftId)
                .filter(Objects::nonNull)
                .distinct()
                .map(this::shiftById)
                .filter(Objects::nonNull)
                .toList();
    }

    /** 全局节假日行 by 日期 (可空语义) */
    @Transactional(readOnly = true)
    public AttendanceHolidayEntity holiday(LocalDate date) {
        return holidayMapper.selectOne(Wrappers.<AttendanceHolidayEntity>lambdaQuery()
                .eq(AttendanceHolidayEntity::getHolidayDate, date)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    /** 组级特殊日期行 (可空语义) */
    @Transactional(readOnly = true)
    public AttendanceGroupSpecialDayEntity specialDay(Long groupId, LocalDate date) {
        return specialDayMapper.selectOne(
                Wrappers.<AttendanceGroupSpecialDayEntity>lambdaQuery()
                        .eq(AttendanceGroupSpecialDayEntity::getGroupId, groupId)
                        .eq(AttendanceGroupSpecialDayEntity::getSpecialDate, date)
                        .last(OaConstants.SQL_LIMIT_ONE));
    }

    /**
     * 双周周序奇偶: 0 = 锚周同偶 (用 workdays) / 1 = 错位周 (用 workdays2)。
     * 周一为周界 (date 回退到本周一), 与锚相隔整周数 mod 2。
     */
    private int weekParity(LocalDate date) {
        LocalDate monday = date.minusDays(date.getDayOfWeek().getValue() - 1L);
        long weeks = ChronoUnit.WEEKS.between(BIWEEKLY_EPOCH, monday);
        return (int) (((weeks % 2) + 2) % 2);
    }
}
