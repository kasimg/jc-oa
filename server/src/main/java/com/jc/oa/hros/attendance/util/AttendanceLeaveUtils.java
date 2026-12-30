package com.jc.oa.hros.attendance.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Map;

/**
 * 请假半天粒度归一单源 (V117〔自研定案〕, 日结冲抵与假期余额共用同一天花板判定)。
 * 半日档码值只读消费 approval hros_approval_form.start_slot/end_slot, 与 approval
 * ApprovalLeaveSlotEnum 对齐 (1=上午/2=下午, 见 AttendanceConstants.LEAVE_SLOT_*);
 * 本 util 只按数值判定「归属日当日算半天还是整天」, 不 import approval 枚举避免域耦合。
 * 半天边界: 起始日下午起 (start_slot=PM) → 起始日半天; 结束日上午止 (end_slot=AM) → 结束日半天;
 * 两档皆空 (旧整天载荷) 或中间整日 → 全天。
 */
public final class AttendanceLeaveUtils {

    /** 半天 = 0.5 天 (月报/余额请假天数出小数, 禁 double/float 字段故 BigDecimal; valueOf 非字符串字面量免收编) */
    public static final BigDecimal HALF_DAY = BigDecimal.valueOf(0.5);
    /** 全天 = 1 天 */
    public static final BigDecimal FULL_DAY = BigDecimal.ONE;

    private AttendanceLeaveUtils() {
    }

    /** 归属日是否为该假单的半天边界 (起始日下午 or 结束日上午; 单日两档独立判定) */
    public static boolean isHalfDay(LocalDate date, LocalDate startDate, LocalDate endDate,
            Integer startSlot, Integer endSlot) {
        if (date.equals(startDate) && isSlot(startSlot, AttendanceConstants.LEAVE_SLOT_PM)) {
            return true;
        }
        return date.equals(endDate) && isSlot(endSlot, AttendanceConstants.LEAVE_SLOT_AM);
    }

    /** 归属日请假天数 (半天 0.5 / 全天 1; 余额「已用」聚合口径) */
    public static BigDecimal dayFraction(LocalDate date, LocalDate startDate, LocalDate endDate,
            Integer startSlot, Integer endSlot) {
        return isHalfDay(date, startDate, endDate, startSlot, endSlot) ? HALF_DAY : FULL_DAY;
    }

    /** 归属日冲抵粒度标记 (hros_att_daily.leave_portion: 2=半天 / 1=整天) */
    public static int dailyPortion(LocalDate date, LocalDate startDate, LocalDate endDate,
            Integer startSlot, Integer endSlot) {
        return isHalfDay(date, startDate, endDate, startSlot, endSlot)
                ? AttendanceConstants.DAILY_PORTION_HALF
                : AttendanceConstants.DAILY_PORTION_FULL;
    }

    /**
     * 归属日免卡段单源 (V222 G3, hros_att_daily.leave_free_slot): 起始日下午起 → 免下午
     * (上午须打卡); 结束日上午止 → 免上午 (下午须打卡); 其余 (整天假/中间日/无假) → 整天免卡。
     * 非请假日由调用方折 {@link AttendanceConstants#LEAVE_FREE_NONE} (本方法只判已批假覆盖日)。
     */
    public static int freeSlotOf(LocalDate date, LocalDate startDate, LocalDate endDate,
            Integer startSlot, Integer endSlot) {
        if (date.equals(startDate) && isSlot(startSlot, AttendanceConstants.LEAVE_SLOT_PM)) {
            return AttendanceConstants.LEAVE_FREE_PM;
        }
        if (date.equals(endDate) && isSlot(endSlot, AttendanceConstants.LEAVE_SLOT_AM)) {
            return AttendanceConstants.LEAVE_FREE_AM;
        }
        return AttendanceConstants.LEAVE_FREE_FULL;
    }

    private static boolean isSlot(Integer slot, int code) {
        return slot != null && slot == code;
    }

    /** 免卡段 (档码 + 小时窗口; from/to 仅 TIME 档非空, 锚平移输入; 请假 V300 / 公差 V301 共用) */
    public record LeaveFree(int slot, LocalTime from, LocalTime to) {
        public static LeaveFree of(int slot) {
            return new LeaveFree(slot, null, null);
        }
    }

    /**
     * 小时假免卡段推导 (V300, 日结与模拟预演共用): 半日档优先 (原机制不动); 档空 + ext.hours +
     * 起止时刻齐 → TIME 窗口; 窗口 ⊇ 整班 → FULL 退化; hours/时刻缺或非法 → FULL 回落
     * (技术降级不挡人, 历史无时刻单不翻案)。窗口裁剪单源 {@link #freeWindowOf}。
     */
    public static LeaveFree freeOf(LocalTime workStart, LocalTime workEnd, LocalDate date,
            LocalDate startDate, LocalDate endDate, Integer startSlot, Integer endSlot, String ext) {
        int slot = freeSlotOf(date, startDate, endDate, startSlot, endSlot);
        if (slot != AttendanceConstants.LEAVE_FREE_FULL) {
            return LeaveFree.of(slot);
        }
        Map<String, Object> map = OaTexts.hasText(ext) ? OaJsonb.readMap(ext) : Map.of();
        Object hoursRaw = map.get(AttendanceArchiveConstants.EXT_KEY_HOURS);
        BigDecimal hours = hoursRaw == null ? null : OaTexts.num(String.valueOf(hoursRaw));
        if (hours == null) {
            return LeaveFree.of(AttendanceConstants.LEAVE_FREE_FULL);
        }
        return freeWindowOf(workStart, workEnd, date, startDate, endDate,
                timeOf(map, AttendanceArchiveConstants.EXT_KEY_START_TIME),
                timeOf(map, AttendanceArchiveConstants.EXT_KEY_END_TIME));
    }

    /**
     * 公差免卡窗口推导 (V301, 外出 10 / 出差 11 共用): 纯时刻差 (不要求 hours); 无时刻/非法 →
     * FULL 整天公差 (历史单守恒); 部分窗 → TIME 窗外按卡判。请假优先互斥在调用方 resolve 判。
     */
    public static LeaveFree tripFreeOf(LocalTime workStart, LocalTime workEnd, LocalDate date,
            LocalDate startDate, LocalDate endDate, String ext) {
        Map<String, Object> map = OaTexts.hasText(ext) ? OaJsonb.readMap(ext) : Map.of();
        return freeWindowOf(workStart, workEnd, date, startDate, endDate,
                timeOf(map, AttendanceArchiveConstants.EXT_KEY_START_TIME),
                timeOf(map, AttendanceArchiveConstants.EXT_KEY_END_TIME));
    }

    /**
     * 免卡窗口裁剪单源 (请假/公差共用): 时刻缺/倒挂 → FULL; 跨天单按日裁剪 (首日 [起时刻,班止] /
     * 末日 [班起,止时刻] / 中间日整班); 窗口 ⊇ 整班 → FULL 退化; 其余 → TIME 部分窗。
     */
    public static LeaveFree freeWindowOf(LocalTime workStart, LocalTime workEnd, LocalDate date,
            LocalDate startDate, LocalDate endDate, LocalTime from, LocalTime to) {
        if (from == null || to == null || !to.isAfter(from)) {
            return LeaveFree.of(AttendanceConstants.LEAVE_FREE_FULL);
        }
        LocalTime dayFrom = date.equals(startDate) ? from : workStart;
        LocalTime dayTo = date.equals(endDate) ? to : workEnd;
        if (!dayFrom.isAfter(workStart) && !dayTo.isBefore(workEnd)) {
            return LeaveFree.of(AttendanceConstants.LEAVE_FREE_FULL);
        }
        return new LeaveFree(AttendanceConstants.LEAVE_FREE_TIME, dayFrom, dayTo);
    }

    /** ext 时刻键 (HH:mm; 缺键/非法折 null 走回落) */
    private static LocalTime timeOf(Map<String, Object> map, String key) {
        Object raw = map.get(key);
        if (raw == null) {
            return null;
        }
        try {
            return LocalTime.parse(OaTexts.trim(String.valueOf(raw)));
        } catch (DateTimeParseException e) { // swallow-ok: 假单时刻非法是业务判定输入, 折回落 FULL 不挡打卡
            return null;
        }
    }
}
