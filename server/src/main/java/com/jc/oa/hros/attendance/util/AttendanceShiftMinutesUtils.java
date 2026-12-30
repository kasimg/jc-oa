package com.jc.oa.hros.attendance.util;

import com.jc.oa.common.base.OaShiftMinutesUtils;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 班次派生分钟折算 (工资考勤全链刀② A2/A3; V220 起为 common.base.OaShiftMinutesUtils
 * 的实体门面, 折算逻辑唯一实现住共享单源): 上午 min / 下午 min / 全天 min 全部从每人
 * 当天挂的班次「上班区间 + 午休」派生 —— 不存在全局「标准日工时」参数 (总计划 §3 A2)。
 * 固定班 09:00~18:00 + 午休 12:00~13:30 → 180 / 270 / 450; 半天上下午**不等值**。
 * 折天 = min ÷ 当日班次全天 min (A3, 三位小数)。
 * 纯静态不进库 (红线 E20 纯静态住 util/); 日结引擎、审批回写、月报聚合、导出共用。
 */
public final class AttendanceShiftMinutesUtils {

    /** 折天小数位 (hros_att_monthly.personal_leave_days NUMERIC(6,3) 同宽) */
    public static final int DAY_SCALE = 3;

    private AttendanceShiftMinutesUtils() {
    }

    /** 全天 min = 上班区间 − 午休 (空班/休息班折 0) */
    public static int fullDayMinutes(AttendanceShiftEntity shift) {
        return shift == null ? 0
                : OaShiftMinutesUtils.fullDayMinutes(shift.getWorkStart(), shift.getWorkEnd(),
                        shift.getRestStart(), shift.getRestEnd());
    }

    /** 上午 min = 上班起 → 午休起 (V220 纯派生, 无半天锚/多段兜底) */
    public static int amMinutes(AttendanceShiftEntity shift) {
        return shift == null ? 0
                : OaShiftMinutesUtils.amMinutes(shift.getWorkStart(), shift.getWorkEnd(),
                        shift.getRestStart(), shift.getRestEnd());
    }

    /** 下午 min = 全天 − 上午 (单源派生, 保证上午 + 下午 = 全天) */
    public static int pmMinutes(AttendanceShiftEntity shift) {
        return shift == null ? 0
                : OaShiftMinutesUtils.pmMinutes(shift.getWorkStart(), shift.getWorkEnd(),
                        shift.getRestStart(), shift.getRestEnd());
    }

    /**
     * [from, to] 内的班次工作分钟: 上班区间与区间重叠 − 午休与区间重叠。
     * 区间倒置/空班折 0; 加班计时 (C4 休息日 = 申请时段 ∩ 上下班卡 − 午休) 与半天切分共用。
     */
    public static int minutesWithin(AttendanceShiftEntity shift, LocalTime from, LocalTime to) {
        return shift == null ? 0
                : OaShiftMinutesUtils.minutesWithin(shift.getWorkStart(), shift.getWorkEnd(),
                        shift.getRestStart(), shift.getRestEnd(), from, to);
    }

    /**
     * 请假单归属日的请假分钟 (班次派生): 起始日下午起 (start_slot=PM) → 下午 min;
     * 结束日上午止 (end_slot=AM) → 上午 min; 其余整日 → 全天 min。
     * 半天判定单源 {@link AttendanceLeaveUtils#isHalfDay}; 与 leave_portion 标记同一天花板。
     */
    public static int leaveMinutesOf(AttendanceShiftEntity shift, LocalDate date, LocalDate startDate,
            LocalDate endDate, Integer startSlot, Integer endSlot) {
        if (!AttendanceLeaveUtils.isHalfDay(date, startDate, endDate, startSlot, endSlot)) {
            return fullDayMinutes(shift);
        }
        boolean pmStart = date.equals(startDate) && startSlot != null
                && startSlot == AttendanceConstants.LEAVE_SLOT_PM;
        return pmStart ? pmMinutes(shift) : amMinutes(shift);
    }

    /** 折天 = min ÷ 全天 min (三位小数, HALF_UP; 分母 0 折 0 —— 休息班/空班不计天) */
    public static BigDecimal days(int minutes, int fullDayMinutes) {
        if (minutes <= 0 || fullDayMinutes <= 0) {
            return BigDecimal.ZERO.setScale(DAY_SCALE, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(fullDayMinutes), DAY_SCALE,
                RoundingMode.HALF_UP);
    }

    /** 小时 (一位小数) → 分钟 (四舍五入到整分; 空/负折 0) */
    public static int hoursToMinutes(BigDecimal hours) {
        if (hours == null || hours.signum() <= 0) {
            return 0;
        }
        return hours.multiply(BigDecimal.valueOf(60)).setScale(0, RoundingMode.HALF_UP).intValue();
    }
}
