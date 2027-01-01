package com.jc.oa.hros.attendance.service;

import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 排班写入守卫: ① 保密区排班制组周期封账后锁死该周期全部排班写入
 * (手动设班/铺排/导入/自助选班/调换班回写); ② 铺排休位/导入「休息」需要的唯一休息班闸。
 * 普通考勤组维持原状 (不新增封账锁, 管理区/基地不变)。
 */
@Component
@RequiredArgsConstructor
public class AttendanceScheduleWriteValidator {

    private final AttendanceGroupMonthQueryService groupMonthQueryService;
    private final AttendancePeriodService periodService;
    private final AttendanceCalendarService calendarService;

    /** 周期封账锁 (仅保密区排班制组生效; [from, to] 任一日期所在周期已封账 = 整次拒) */
    public void requirePeriodOpen(AttendanceGroupEntity group, java.time.LocalDate from,
            java.time.LocalDate to) {
        if (group == null || !periodService.isSpecialGroup(group)) {
            return;
        }
        for (AttendancePeriodService.PeriodWindow window
                : periodService.overlapping(group, from, to)) {
            if (groupMonthQueryService.isSealed(group.getId(), window.label().getYear(),
                    window.label().getMonthValue())) {
                throw AttendanceErrorCode.SCHEDULE_PERIOD_SEALED.of(group.getName(),
                        window.label().getYear(), window.label().getMonthValue());
            }
        }
    }

    /** 周期计划休位铺排: 休息班必须唯一存在, 否则拒 (ATT-1133) */
    public AttendanceShiftEntity requirePlanRestShift(AttendanceGroupEntity group) {
        AttendanceShiftEntity rest = calendarService.restShiftOrNull();
        if (rest == null) {
            throw AttendanceErrorCode.SCHEDULE_PLAN_REST_SHIFT_REQUIRED.of(group.getName());
        }
        return rest;
    }

    /** Excel 导入「休息」词面: 休息班必须唯一存在, 否则拒 (ATT-1132) */
    public AttendanceShiftEntity requireImportRestShift() {
        AttendanceShiftEntity rest = calendarService.restShiftOrNull();
        if (rest == null) {
            throw AttendanceErrorCode.REST_SHIFT_NOT_FOUND.of();
        }
        return rest;
    }
}