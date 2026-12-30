package com.jc.oa.hros.attendance.util;

import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.entity.AttendancePunchEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils.Evaluation;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils.StageWindow;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * 请假段按卡判评估 (V300 自 AttendanceStageUtils 拆出防 300 行, 红线 E20 纯静态住 util/):
 * 半天假 (V222 G3) 与小时假 (V300) 的免卡段外按卡判 + 锚平移, 判定共用 AttendanceStageUtils
 * 的卡位/迟到早退折算单源。日结引擎与打卡模拟预演经 evaluate 同源消费。
 */
public final class AttendanceLeaveStageUtils {

    private AttendanceLeaveStageUtils() {
    }

    /**
     * 半天假另半天按卡判 (V222 G3): 须有上班卡 + 下班卡各一 (缺任一 = 缺卡; 全无卡同判缺卡,
     * 有半天假批着不算旷工); 免上午假 (AM, 下午返岗) 迟到锚 = 下午段起 (午休止, 缺列退上班起),
     * 早退锚 = 末段止不变; 免下午假 (PM, 中午离岗) 迟到锚 = 一段起, 离岗卡属免卡段不判早退。
     */
    public static Evaluation evaluateHalfLeave(List<AttendancePunchEntity> punches,
            AttendanceShiftEntity shift, List<StageWindow> windows, int graceMinutes,
            int leaveFreeSlot) {
        LocalDateTime on = AttendanceStageUtils.firstOnOf(punches, windows.get(0).no());
        LocalDateTime off = AttendanceStageUtils.lastOffOf(punches, windows.get(windows.size() - 1).no());
        LocalTime lateAnchor = leaveFreeSlot == AttendanceConstants.LEAVE_FREE_AM
                ? afternoonStart(shift) : windows.get(0).start();
        int late = AttendanceStageUtils.lateMinutes(on, lateAnchor, graceMinutes);
        int early = leaveFreeSlot == AttendanceConstants.LEAVE_FREE_PM ? 0
                : AttendanceStageUtils.earlyMinutes(off, windows.get(windows.size() - 1).end());
        boolean missCard = on == null || off == null;
        AttendanceDailyStatusEnum status = missCard ? AttendanceDailyStatusEnum.MISS_CARD
                : late > 0 ? AttendanceDailyStatusEnum.LATE
                : early > 0 ? AttendanceDailyStatusEnum.EARLY : AttendanceDailyStatusEnum.NORMAL;
        return new Evaluation(late, early, missCard, status);
    }

    /** 下午段起锚 (V220 上班区间+午休模型 = 午休止; 午休列缺省退上班起, DB CHECK 兜底理论不缺) */
    private static LocalTime afternoonStart(AttendanceShiftEntity shift) {
        if (shift != null && shift.getRestEnd() != null) {
            return shift.getRestEnd();
        }
        return shift == null ? null : shift.getWorkStart();
    }

    /**
     * 小时假/公差窗外按卡判 (V300/V301): 窗覆盖班起 → 迟到锚 = 窗止; 覆盖班止 → 早退锚 = 窗起;
     * 班中窗锚不动; 缺任一卡 = 缺卡 (有假/公差批着不判旷工)。
     * 迟到/早退均取「卡到锚间的班次工时」(minutesWithin 扣午休间隙): 上午窗止于午休前, 下午返岗卡
     * 不算迟到; 午休后出差/请假, 中午离岗卡不算早退。迟到保留宽限阈值语义 (超宽限才计, 计全额)。
     * 凌晨界前下班卡属次日 (班止之后) 不判早退, 同 earlyMinutes 跨日口径。
     */
    public static Evaluation evaluateTimeLeave(List<AttendancePunchEntity> punches,
            AttendanceShiftEntity shift, List<StageWindow> windows, int graceMinutes,
            AttendanceLeaveUtils.LeaveFree free) {
        LocalTime workStart = windows.get(0).start();
        LocalTime workEnd = windows.get(windows.size() - 1).end();
        boolean coversStart = coversStart(free, workStart);
        boolean coversEnd = coversEnd(free, workEnd);
        // 班中窗 (不盖班起班止): 四卡判定 — 离岗卡 (假起) + 返岗卡 (假止) + 早晚卡 (V281)
        if (!coversStart && !coversEnd) {
            return evaluateMidWindow(punches, shift, windows, graceMinutes, free);
        }
        LocalDateTime on = AttendanceStageUtils.firstOnOf(punches, windows.get(0).no());
        LocalDateTime off = AttendanceStageUtils.lastOffOf(punches, windows.get(windows.size() - 1).no());
        LocalTime lateAnchor = coversStart ? free.to() : workStart;
        int late = withinGrace(minutesSinceAnchor(shift, on, lateAnchor), graceMinutes);
        LocalTime earlyAnchor = coversEnd ? free.from() : workEnd;
        int early = earlyUntilAnchor(shift, off, earlyAnchor);
        boolean missCard = on == null || off == null;
        return new Evaluation(late, early, missCard, statusOf(missCard, late, early));
    }

    /**
     * 班中窗四卡判定 (V281, 假/公差共用): 上班卡 (班起) + 离岗卡 (假起) + 返岗卡 (假止) + 下班卡 (班止)。
     * 离岗卡 = 末个早于假止的下班卡; 返岗卡 = 首个晚于假起的上班卡。缺任一卡 = 缺卡 (不旷工)。
     * 晚返岗判迟到 (锚=假止)、早离岗判早退 (锚=假起), 均 minutesWithin 扣午休 + 宽限阈值。
     * 跨午休 (锚点 E): 假起点在午休内 → 离岗锚=午休起; 假止点在午休内 → 返岗锚=午休止。
     */
    private static Evaluation evaluateMidWindow(List<AttendancePunchEntity> punches,
            AttendanceShiftEntity shift, List<StageWindow> windows, int graceMinutes,
            AttendanceLeaveUtils.LeaveFree free) {
        LocalTime workStart = windows.get(0).start();
        LocalTime workEnd = windows.get(windows.size() - 1).end();
        int firstStage = windows.get(0).no();
        int lastStage = windows.get(windows.size() - 1).no();
        LocalDateTime morningOn = AttendanceStageUtils.firstOnOf(punches, firstStage);
        LocalDateTime eveningOff = AttendanceStageUtils.lastOffOf(punches, lastStage);
        LocalDateTime departOff = AttendanceStageUtils.lastOffBefore(punches, firstStage, free.to());
        LocalDateTime returnOn = AttendanceStageUtils.firstOnAfter(punches, firstStage, free.from());
        LocalTime departAnchor = inLunch(free.from(), shift) ? shift.getRestStart() : free.from();
        LocalTime returnAnchor = inLunch(free.to(), shift) ? shift.getRestEnd() : free.to();
        int late = withinGrace(minutesSinceAnchor(shift, morningOn, workStart), graceMinutes)
                + withinGrace(minutesSinceAnchor(shift, returnOn, returnAnchor), graceMinutes);
        int early = minutesUntilAnchor(shift, departOff, departAnchor)
                + earlyUntilAnchor(shift, eveningOff, workEnd);
        boolean missCard = morningOn == null || eveningOff == null || departOff == null || returnOn == null;
        return new Evaluation(late, early, missCard, statusOf(missCard, late, early));
    }

    private static boolean coversStart(AttendanceLeaveUtils.LeaveFree free, LocalTime workStart) {
        return !free.from().isAfter(workStart) && free.to().isAfter(workStart);
    }

    private static boolean coversEnd(AttendanceLeaveUtils.LeaveFree free, LocalTime workEnd) {
        return !free.to().isBefore(workEnd) && free.from().isBefore(workEnd);
    }

    private static int withinGrace(int minutes, int graceMinutes) {
        return minutes > graceMinutes ? minutes : 0;
    }

    /** 卡到锚间班次工时 (on 空 = 0) */
    private static int minutesSinceAnchor(AttendanceShiftEntity shift, LocalDateTime on, LocalTime anchor) {
        return on == null ? 0
                : AttendanceShiftMinutesUtils.minutesWithin(shift, anchor, on.toLocalTime());
    }

    /** 锚到卡间班次工时 (off 空 = 0) */
    private static int minutesUntilAnchor(AttendanceShiftEntity shift, LocalDateTime off, LocalTime anchor) {
        return off == null ? 0
                : AttendanceShiftMinutesUtils.minutesWithin(shift, off.toLocalTime(), anchor);
    }

    /** 早退分钟: 凌晨界前下班卡属次日不判早退 */
    private static int earlyUntilAnchor(AttendanceShiftEntity shift, LocalDateTime off, LocalTime anchor) {
        return off == null || AttendanceAttributionUtils.beforeBoundary(off.toLocalTime())
                ? 0 : AttendanceShiftMinutesUtils.minutesWithin(shift, off.toLocalTime(), anchor);
    }

    private static AttendanceDailyStatusEnum statusOf(boolean missCard, int late, int early) {
        if (missCard) {
            return AttendanceDailyStatusEnum.MISS_CARD;
        }
        if (late > 0) {
            return AttendanceDailyStatusEnum.LATE;
        }
        return early > 0 ? AttendanceDailyStatusEnum.EARLY : AttendanceDailyStatusEnum.NORMAL;
    }

    /** 时刻是否落在午休内 (开区间; 午休缺列折 false) */
    private static boolean inLunch(LocalTime t, AttendanceShiftEntity shift) {
        return shift.getRestStart() != null && shift.getRestEnd() != null
                && t.isAfter(shift.getRestStart()) && t.isBefore(shift.getRestEnd());
    }
}