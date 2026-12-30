package com.jc.oa.hros.attendance.util;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.entity.AttendancePunchEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.enums.AttendancePunchTypeEnum;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 班段纯函数单源 (V144 刀1; V220 收模型; V222 G3 请假免卡段): 班次 → 有效段窗口 (上班区间单窗口) /
 * 可打卡时段判定 / 迟到早退折算 / 班次工时 / 单日状态评估 (整天假恒 LEAVE 清零, 半天假另半天按卡判)。
 * 日结引擎 (AttendanceDailyWriteService) 与读映射共用, 不持状态不进库 (红线 E20 纯静态住 util/)。
 * 上下午时长派生在 {@link AttendanceShiftMinutesUtils} (common 单源包裹)。
 */
public final class AttendanceStageUtils {

    /** 单段窗口 (段序 + 起 + 止; V220 起恒单窗口, 段序恒 1, 打卡段机制保持) */
    public record StageWindow(int no, LocalTime start, LocalTime end) {
    }

    private AttendanceStageUtils() {
    }

    /** 班次有效段窗口 (= 上班区间单窗口; 休息班/缺班折空列表) */
    public static List<StageWindow> windows(AttendanceShiftEntity shift) {
        List<StageWindow> windows = new ArrayList<>();
        if (shift == null || shift.getWorkStart() == null || shift.getWorkEnd() == null) {
            return windows;
        }
        windows.add(new StageWindow(1, shift.getWorkStart(), shift.getWorkEnd()));
        return windows;
    }

    /** 段序合法窗口 (stage_no 越界折空; 打卡按班段落位) */
    public static StageWindow windowOf(AttendanceShiftEntity shift, Integer stageNo) {
        if (stageNo == null || stageNo < AttendanceConstants.STAGE_MIN
                || stageNo > AttendanceConstants.STAGE_MAX) {
            return null;
        }
        List<StageWindow> windows = windows(shift);
        return windows.size() >= stageNo ? windows.get(stageNo - 1) : null;
    }

    /** 末段 (早退锚 = 末段下班时刻; 缺班折 null) */
    public static StageWindow lastWindow(AttendanceShiftEntity shift) {
        List<StageWindow> windows = windows(shift);
        return windows.isEmpty() ? null : windows.get(windows.size() - 1);
    }

    /**
     * 打卡时刻是否落在班次可打卡时段 (card_end ≤ card_start = 次日语义, 企微
     * 「04:00 - 次日03:59」形态; 相等视同跨天 24h 全开放)。班次缺省窗口列折放行
     * (DB NOT NULL DEFAULT 兜底, 理论不缺)。
     */
    public static boolean inCardWindow(AttendanceShiftEntity shift, LocalTime time) {
        if (shift == null || shift.getCardStart() == null || shift.getCardEnd() == null) {
            return true;
        }
        LocalTime start = shift.getCardStart();
        LocalTime end = shift.getCardEnd();
        if (end.isAfter(start)) {
            return !time.isBefore(start) && !time.isAfter(end);
        }
        return !time.isBefore(start) || !time.isAfter(end);
    }

    /**
     * 打卡归属日 (G4 企微口径, 实现单源 {@link AttendanceAttributionUtils}): 凌晨界 (04:00) 前的下班卡
     * 归前一天; 上班卡与界后卡归自然日。保留本入口供既有调用点与纯函数测试直调。
     */
    public static LocalDate attributionDate(LocalDateTime punchedAt, Integer punchType) {
        return AttendanceAttributionUtils.attributionDate(punchedAt, punchType);
    }

    /** 迟到分钟 (最早上班卡 vs 一段上班时刻; 宽限内不算, 缺卡侧记 0) */
    public static int lateMinutes(LocalDateTime firstOn, LocalTime stageStart, int graceMinutes) {
        if (firstOn == null || stageStart == null) {
            return 0;
        }
        long minutes = Duration.between(stageStart, firstOn.toLocalTime()).toMinutes();
        return minutes > graceMinutes ? (int) minutes : 0;
    }

    /**
     * 早退分钟 (最晚下班卡 vs 末段下班时刻; 缺卡侧记 0)。
     * G4 跨日: 凌晨界前下班卡属次日时刻, 与当日末段止比需减一天 (否则次日 01:00 下班卡会被
     * 算成早退 17 小时); 班次跨夜被写侧闸拒 (ATT-1004), 故界前下班卡恒为次日。
     */
    public static int earlyMinutes(LocalDateTime lastOff, LocalTime stageEnd) {
        if (lastOff == null || stageEnd == null) {
            return 0;
        }
        long minutes = Duration.between(lastOff.toLocalTime(), stageEnd).toMinutes();
        if (AttendanceAttributionUtils.beforeBoundary(lastOff.toLocalTime())) {
            minutes -= Duration.ofDays(1).toMinutes();
        }
        return minutes > 0 ? (int) minutes : 0;
    }

    /**
     * 班次工时折算 (小时, 一位小数): 上班区间 − 午休 (午休写侧闸落区间内, DB CHECK 兜底)。
     * 空班折 0; 超一天档位不可能 (同日区间, DB CHECK 兜底)。
     */
    public static BigDecimal workHours(AttendanceShiftEntity shift) {
        long seconds = 0;
        for (StageWindow w : windows(shift)) {
            seconds += Duration.between(w.start(), w.end()).getSeconds();
        }
        if (shift != null && shift.getRestStart() != null && shift.getRestEnd() != null) {
            seconds -= Duration.between(shift.getRestStart(), shift.getRestEnd()).getSeconds();
        }
        if (seconds <= 0) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(seconds)
                .divide(BigDecimal.valueOf(3600), 1, RoundingMode.HALF_UP);
    }

    /** 班次上下班连写词面 (「09:00~18:00」单区间; 空班空串) */
    public static String spanText(AttendanceShiftEntity shift) {
        List<StageWindow> windows = windows(shift);
        if (windows.isEmpty()) {
            return OaConstants.EMPTY;
        }
        List<String> parts = new ArrayList<>();
        for (StageWindow w : windows) {
            parts.add(String.join(AttendanceConstants.SPAN_SEP,
                    w.start().toString(), w.end().toString()));
        }
        return String.join(AttendanceConstants.SPAN_SPACE, parts);
    }

    /**
     * 周序号列表 → 位图 (实现单源 {@link AttendanceWorkdayUtils}): bit0=周一; 值域 1~7, 元素非法 ATT-1006。
     * 保留本入口供既有调用点直用。
     */
    public static int workdayBitmap(List<Integer> workdays) {
        return AttendanceWorkdayUtils.workdayBitmap(workdays);
    }

    /** 可空周序号列表 → 位图 (空列表/空值折 null, 双周下周位图未传语义) */
    public static Integer workdayBitmapOptional(List<Integer> workdays) {
        return AttendanceWorkdayUtils.workdayBitmapOptional(workdays);
    }

    /** 指定班段最早上班卡 (流水已按时刻升序; 无命中 null) */
    public static LocalDateTime firstOnOf(List<AttendancePunchEntity> punches, int stageNo) {
        for (AttendancePunchEntity p : punches) {
            if (Integer.valueOf(AttendancePunchTypeEnum.ON_DUTY.code()).equals(p.getPunchType())
                    && Integer.valueOf(stageNo).equals(p.getStageNo())) {
                return p.getPunchedAt();
            }
        }
        return null;
    }

    /** 指定班段最晚下班卡 (正序末个命中; 无命中 null) */
    public static LocalDateTime lastOffOf(List<AttendancePunchEntity> punches, int stageNo) {
        LocalDateTime found = null;
        for (AttendancePunchEntity p : punches) {
            if (Integer.valueOf(AttendancePunchTypeEnum.OFF_DUTY.code()).equals(p.getPunchType())
                    && Integer.valueOf(stageNo).equals(p.getStageNo())) {
                found = p.getPunchedAt();
            }
        }
        return found;
    }

    /** 指定班段首个晚于 after 的上班卡 (班中窗返岗卡定位; 流水升序, 无命中 null) */
    public static LocalDateTime firstOnAfter(List<AttendancePunchEntity> punches, int stageNo, LocalTime after) {
        for (AttendancePunchEntity p : punches) {
            if (Integer.valueOf(AttendancePunchTypeEnum.ON_DUTY.code()).equals(p.getPunchType())
                    && Integer.valueOf(stageNo).equals(p.getStageNo())
                    && p.getPunchedAt().toLocalTime().isAfter(after)) {
                return p.getPunchedAt();
            }
        }
        return null;
    }

    /** 指定班段末个早于 before 的下班卡 (班中窗离岗卡定位; 无命中 null) */
    public static LocalDateTime lastOffBefore(List<AttendancePunchEntity> punches, int stageNo, LocalTime before) {
        LocalDateTime found = null;
        for (AttendancePunchEntity p : punches) {
            if (Integer.valueOf(AttendancePunchTypeEnum.OFF_DUTY.code()).equals(p.getPunchType())
                    && Integer.valueOf(stageNo).equals(p.getStageNo())
                    && p.getPunchedAt().toLocalTime().isBefore(before)) {
                found = p.getPunchedAt();
            }
        }
        return found;
    }

    /** 缺卡判定: 任一段缺上班或下班卡 (V144 多段口径; 单段班退化为原两卡口径) */
    public static boolean missAnyStage(List<AttendancePunchEntity> punches,
            List<StageWindow> windows) {
        for (StageWindow window : windows) {
            if (firstOnOf(punches, window.no()) == null
                    || lastOffOf(punches, window.no()) == null) {
                return true;
            }
        }
        return false;
    }

    /** 当日任意类型最早卡 (展示位; 空流水 null) */
    public static LocalDateTime firstAny(List<AttendancePunchEntity> punches) {
        return punches.isEmpty() ? null : punches.get(0).getPunchedAt();
    }

    /** 当日任意类型最晚卡 (展示位; 空流水 null) */
    public static LocalDateTime lastAny(List<AttendancePunchEntity> punches) {
        return punches.isEmpty() ? null : punches.get(punches.size() - 1).getPunchedAt();
    }

    /** 时刻所在段推导 (早于一段止 = 一段 … 否则末段; 空窗折 1) —— 自助打卡与模拟打卡共用 */
    public static int stageNoAt(List<StageWindow> windows, LocalTime time) {
        for (StageWindow window : windows) {
            if (time.isBefore(window.end())) {
                return window.no();
            }
        }
        return windows.isEmpty() ? AttendanceConstants.STAGE_MIN
                : windows.get(windows.size() - 1).no();
    }

    /**
     * 单日状态评估共用件 (V218 自日结引擎抽取, 打卡模拟预演同源复用 —— 判定逻辑只留一份拷贝):
     * 一次算齐迟到/早退/缺卡/状态优先级。入参 windows 非空 (调用方先闸班次锚), tripDay = 整天公差
     * (按出勤收口, 迟到早退缺卡全零), tripFree = 部分公差窗口 (V301, 窗外按卡判, null = 无),
     * free = 请假免卡段 (单源 AttendanceLeaveUtils.freeOf, 非请假日调用方折 NONE)。
     * 口径: 整天公差 → NORMAL 全零; 部分公差窗 (V301) → 窗外按卡判 + 锚平移 (同小时假);
     * 整天免卡 (FULL) → 状态恒 LEAVE, 迟到早退缺卡全零 (V222 清零, 旧版仅月报丢弃);
     * 半天免卡 (AM/PM) → 另半天按卡判 (缺任一卡 = 缺卡, 不判旷工), 状态不再恒 LEAVE;
     * 小时假窗口 (TIME, V300) → 窗外按卡判 + 锚平移 (假窗覆盖班起迟到锚=假止/覆盖班止早退锚=假起)。
     * 公差与请假互斥 (resolve 保证 leave != null → tripDay=false/tripFree=null)。
     */
    public record Evaluation(int lateMinutes, int earlyMinutes, boolean missCard,
            AttendanceDailyStatusEnum status) {
    }

    public static Evaluation evaluate(List<AttendancePunchEntity> punches,
            AttendanceShiftEntity shift, List<StageWindow> windows, int graceMinutes,
            boolean tripDay, AttendanceLeaveUtils.LeaveFree tripFree, AttendanceLeaveUtils.LeaveFree free) {
        if (tripDay) {
            return new Evaluation(0, 0, false, AttendanceDailyStatusEnum.NORMAL);
        }
        if (tripFree != null && tripFree.slot() == AttendanceConstants.LEAVE_FREE_TIME) {
            return AttendanceLeaveStageUtils.evaluateTimeLeave(punches, shift, windows, graceMinutes, tripFree);
        }
        int leaveFreeSlot = free.slot();
        if (leaveFreeSlot == AttendanceConstants.LEAVE_FREE_FULL) {
            return new Evaluation(0, 0, false, AttendanceDailyStatusEnum.LEAVE);
        }
        if (leaveFreeSlot == AttendanceConstants.LEAVE_FREE_AM
                || leaveFreeSlot == AttendanceConstants.LEAVE_FREE_PM) {
            return AttendanceLeaveStageUtils.evaluateHalfLeave(punches, shift, windows, graceMinutes, leaveFreeSlot);
        }
        if (leaveFreeSlot == AttendanceConstants.LEAVE_FREE_TIME) {
            return AttendanceLeaveStageUtils.evaluateTimeLeave(punches, shift, windows, graceMinutes, free);
        }
        int late = lateMinutes(firstOnOf(punches, windows.get(0).no()),
                windows.get(0).start(), graceMinutes);
        int early = earlyMinutes(
                lastOffOf(punches, windows.get(windows.size() - 1).no()),
                windows.get(windows.size() - 1).end());
        boolean missCard = missAnyStage(punches, windows);
        return new Evaluation(late, early, missCard, decide(punches, missCard, late, early));
    }

    /** 非请假日状态优先级单源 (absent > miss-card > late > early > normal; 假/公差在 evaluate 直收口) */
    private static AttendanceDailyStatusEnum decide(List<AttendancePunchEntity> punches,
            boolean missCard, int lateMinutes, int earlyMinutes) {
        if (punches.isEmpty()) {
            return AttendanceDailyStatusEnum.ABSENT;
        }
        if (missCard) {
            return AttendanceDailyStatusEnum.MISS_CARD;
        }
        if (lateMinutes > 0) {
            return AttendanceDailyStatusEnum.LATE;
        }
        if (earlyMinutes > 0) {
            return AttendanceDailyStatusEnum.EARLY;
        }
        return AttendanceDailyStatusEnum.NORMAL;
    }
}
