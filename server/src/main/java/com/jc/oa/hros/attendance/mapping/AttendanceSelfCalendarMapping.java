package com.jc.oa.hros.attendance.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.dto.AttendanceDailyView;
import com.jc.oa.hros.attendance.dto.AttendancePunchView;
import com.jc.oa.hros.attendance.dto.AttendanceSelfCalendarDayView;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceShiftTypeEnum;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils;
import java.time.LocalDate;
import java.util.List;

/**
 * 门户自助月打卡日历读路径映射 (纯函数族; 从 {@link AttendanceMapping} 析出 —— 并入 main 后
 * 主映射文件已顶 300 行巨文件闸, 自助月历日格装配独立成篇, 形状照 AttendanceMapping 静态纯函数口径)。
 */
public final class AttendanceSelfCalendarMapping {

    private AttendanceSelfCalendarMapping() {
    }

    /**
     * 门户自助月打卡日历日格 (纯函数: 日期 + 应上班次锚 (可空) + 日结行 (可空) + 当日卡 → 视图)。
     * 班次锚由调用方按日结引擎 shiftFor 同口径算好传入 (排班制 = 排班矩阵行班次;
     * 固定制 = 日历判定 + 挂接班次); workday 判定与引擎 recalcOne 同构
     * (班次锚 null 或休息班 = 休, 词面空串)。
     */
    public static AttendanceSelfCalendarDayView calendarDay(LocalDate date,
            AttendanceShiftEntity shift, AttendanceDailyView daily, List<AttendancePunchView> punches) {
        boolean workday = shift != null
                && !Integer.valueOf(AttendanceShiftTypeEnum.REST.code()).equals(shift.getShiftType());
        return new AttendanceSelfCalendarDayView(
                date.format(OaTime.DATE),
                workday,
                shift == null ? OaConstants.EMPTY : OaTexts.text(shift.getName()),
                shift == null ? OaConstants.EMPTY : AttendanceStageUtils.spanText(shift),
                daily == null ? null : daily.status(),
                daily == null ? OaConstants.EMPTY : daily.statusText(),
                punches);
    }
}
