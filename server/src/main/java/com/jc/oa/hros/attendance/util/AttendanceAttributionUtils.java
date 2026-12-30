package com.jc.oa.hros.attendance.util;

import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.enums.AttendancePunchTypeEnum;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 打卡归属日纯函数 (G4 企微口径, 2026-11-14 打卡解禁线刀①自 {@link AttendanceStageUtils} 抽出防超 300 行):
 * 凌晨界 (04:00) 前的下班卡归前一天 —— 夜班/加班的次日凌晨下班卡不能落到次日判缺卡;
 * 上班卡与界后卡归自然日。落卡物化 (AttendanceFactory.punch) 与判罚折算
 * (AttendanceStageUtils.earlyMinutes) 双侧共用本单源。
 */
public final class AttendanceAttributionUtils {

    private AttendanceAttributionUtils() {
    }

    /** 打卡归属日 (punchType 空/非下班卡 = 自然日; 下班卡在凌晨界前 = 前一天) */
    public static LocalDate attributionDate(LocalDateTime punchedAt, Integer punchType) {
        LocalDate natural = punchedAt.toLocalDate();
        boolean isOffDuty = Integer.valueOf(AttendancePunchTypeEnum.OFF_DUTY.code())
                .equals(punchType);
        if (!isOffDuty || !beforeBoundary(punchedAt.toLocalTime())) {
            return natural;
        }
        return natural.minusDays(1);
    }

    /** 时刻是否落在归属日凌晨界之前 (界前下班卡 = 归属日的次日时刻, 与当日末段止比需减一天) */
    public static boolean beforeBoundary(LocalTime time) {
        return time.isBefore(AttendanceConstants.ATTRIBUTION_BOUNDARY_TIME);
    }
}
