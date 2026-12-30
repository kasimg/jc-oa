package com.jc.oa.common.base;

import java.time.Duration;
import java.time.LocalTime;

/**
 * 班次分钟折算共享单源 (V220 班次模型精简刀: 考勤/审批两份副本收敛于此)。
 * 企微式「上班区间 + 午休」模型 (V220 起, 午休工作班必配): 上下午纯派生无兜底 ——
 * 上午 = 上班起 → 午休起, 下午 = 午休止 → 下班止, 全天 = 上班区间 − 午休;
 * 固定班 09:00~18:00 + 午休 12:00~13:30 → 上午 180 / 下午 270 / 全天 450, 半天不等值。
 * 纯静态零域依赖 (红线: 零域依赖才进 common/base; 纯函数住 Utils)。
 */
public final class OaShiftMinutesUtils {

    private OaShiftMinutesUtils() {
    }

    /** 全天 min = 上班区间 − 落在区间内的午休 (缺班折 0) */
    public static int fullDayMinutes(LocalTime workStart, LocalTime workEnd,
            LocalTime restStart, LocalTime restEnd) {
        if (!validRange(workStart, workEnd)) {
            return 0;
        }
        long minutes = Duration.between(workStart, workEnd).toMinutes();
        if (restAnchored(workStart, workEnd, restStart, restEnd)) {
            minutes -= Duration.between(restStart, restEnd).toMinutes();
        }
        return (int) Math.max(0, minutes);
    }

    /**
     * 上午 min = 上班起 → 午休起 (午休成对且落在上班区间内才按锚折;
     * 午休缺/越界退化为全天对半下取整 —— 内存构造实体/旧行的防御, DB CHECK 钉午休必配)。
     */
    public static int amMinutes(LocalTime workStart, LocalTime workEnd,
            LocalTime restStart, LocalTime restEnd) {
        if (!validRange(workStart, workEnd)) {
            return 0;
        }
        if (restAnchored(workStart, workEnd, restStart, restEnd)) {
            return (int) Duration.between(workStart, restStart).toMinutes();
        }
        return fullDayMinutes(workStart, workEnd, restStart, restEnd) / 2;
    }

    /** 下午 min = 全天 − 上午 (单源派生, 保证上午 + 下午 = 全天) */
    public static int pmMinutes(LocalTime workStart, LocalTime workEnd,
            LocalTime restStart, LocalTime restEnd) {
        return Math.max(0, fullDayMinutes(workStart, workEnd, restStart, restEnd)
                - amMinutes(workStart, workEnd, restStart, restEnd));
    }

    /** [from, to] 内的班次工作分钟 = 上班区间重叠 − 午休重叠 (倒置/不相交折 0) */
    public static int minutesWithin(LocalTime workStart, LocalTime workEnd,
            LocalTime restStart, LocalTime restEnd, LocalTime from, LocalTime to) {
        if (!validRange(workStart, workEnd) || from == null || to == null || !to.isAfter(from)) {
            return 0;
        }
        long minutes = overlapMinutes(workStart, workEnd, from, to);
        if (restAnchored(workStart, workEnd, restStart, restEnd)) {
            minutes -= overlapMinutes(restStart, restEnd, from, to);
        }
        return (int) Math.max(0, minutes);
    }

    /** 午休成对且整体落在上班区间内 (V220 DB CHECK 同口径的内存防御) */
    private static boolean restAnchored(LocalTime workStart, LocalTime workEnd,
            LocalTime restStart, LocalTime restEnd) {
        return validRange(restStart, restEnd)
                && !restStart.isBefore(workStart) && !restEnd.isAfter(workEnd);
    }

    /** 两区间重叠 min (任一倒置/不相交折 0) */
    private static long overlapMinutes(LocalTime aFrom, LocalTime aTo, LocalTime bFrom,
            LocalTime bTo) {
        LocalTime from = aFrom.isAfter(bFrom) ? aFrom : bFrom;
        LocalTime to = aTo.isBefore(bTo) ? aTo : bTo;
        if (!to.isAfter(from)) {
            return 0;
        }
        return Duration.between(from, to).toMinutes();
    }

    private static boolean validRange(LocalTime start, LocalTime end) {
        return start != null && end != null && end.isAfter(start);
    }
}
