package com.jc.oa.hros.approval.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalAttendanceRuleTexts;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 审批时间三段式时长单源 (计划档 D3/D5/D39; 纯静态住 util/): 公出/出差 = 起止日期+时刻完整直差
 * (可跨天跨夜), 加班 = 同日直差; 分钟数服务端算好落 ext.durationMinutes, 详情/列表读这一个数。
 * 无时刻/非法/非正差 = null 且不写键 (D38 过渡期服务器不拦必填); duration_hours 列口径不动
 * (本件只写 ext 新键, 不碰时长列与流程「时长」维)。
 * 切片2 扩请假 (D40/D41): 按小时假种 = 起止日期+时刻完整直减 (不限同日, 休息日时刻不剔除);
 * 按天假种 = 调用方传入的考勤日历精算分钟 (leaveCalc 同源), 日历天数另落 ext.durationDays。
 */
public final class ApprovalAttendanceMinutesUtils {

    private static final long MINUTES_PER_DAY = 1440;
    private static final BigDecimal MINUTES_PER_HOUR = BigDecimal.valueOf(60);

    private ApprovalAttendanceMinutesUtils() {
    }

    /** 分钟数 (仅公出/出差/加班; 两端时刻齐备且结束晚于开始, 否则 null) */
    public static Integer minutesOf(ApprovalFormEntity form) {
        return minutesOf(form, extOf(form));
    }

    /**
     * 写侧入口 (发起/重提同走): 三型的 ext.durationMinutes 一律服务端重算 —— 客户端带来的键清除,
     * 无时刻不写; 其余类型/其余键原样不动。空 ext 折 null 不写空对象。
     */
    public static void attach(ApprovalFormEntity form) {
        if (!applies(form.getFormType())) {
            return;
        }
        Map<String, Object> ext = extOf(form);
        ext.remove(ApprovalAttendanceRuleTexts.EXT_KEY_DURATION_MINUTES);
        ext.remove(ApprovalAttendanceRuleTexts.EXT_KEY_DURATION_DAYS);
        Integer minutes = minutesOf(form, ext);
        if (minutes != null) {
            ext.put(ApprovalAttendanceRuleTexts.EXT_KEY_DURATION_MINUTES, minutes);
        }
        form.setExt(ext.isEmpty() ? null : OaJsonb.write(ext));
    }

    /**
     * 请假写侧入口 (D40/D41; 发起/重提同走): byHour = 小时制假种 —— 优先取调用方经端口算好的
     * 窗口工时分钟 hourMinutes (窗口∩班次, 扣午休; 事假工时精算刀 2026-12-07), null 回落
     * 起止日期+时刻完整直减 (未挂组/无时刻旧单; 无时刻 = null 不写); 按天假种 = 考勤日历精算分钟与天数。
     * 客户端带来的两个键一律清除; 返回写入的分钟数 (null = 未写, 供 D40 比对复用)。
     */
    public static Integer attachLeave(ApprovalFormEntity form, boolean byHour, Integer hourMinutes,
            int calendarMinutes, BigDecimal calendarDays) {
        Map<String, Object> ext = extOf(form);
        ext.remove(ApprovalAttendanceRuleTexts.EXT_KEY_DURATION_MINUTES);
        ext.remove(ApprovalAttendanceRuleTexts.EXT_KEY_DURATION_DAYS);
        Integer minutes = byHour
                ? (hourMinutes != null ? positiveOrNull(hourMinutes) : spanMinutesOf(form, ext))
                : positiveOrNull(calendarMinutes);
        if (minutes != null) {
            ext.put(ApprovalAttendanceRuleTexts.EXT_KEY_DURATION_MINUTES, minutes);
        }
        if (!byHour && minutes != null && calendarDays != null && calendarDays.signum() > 0) {
            ext.put(ApprovalAttendanceRuleTexts.EXT_KEY_DURATION_DAYS,
                    calendarDays.stripTrailingZeros());
        }
        form.setExt(ext.isEmpty() ? null : OaJsonb.write(ext));
        return minutes;
    }

    /** 分钟 → 小时 (0.1h HALF_UP, 与 ext.hours 同宽; D40 服务端自算与前端 hours 比对单源) */
    public static BigDecimal hoursOf(int minutes) {
        return BigDecimal.valueOf(minutes).divide(MINUTES_PER_HOUR, 1, RoundingMode.HALF_UP);
    }

    /** 日历分钟折键值 (非正 = null 不写键) */
    private static Integer positiveOrNull(int minutes) {
        return minutes > 0 ? minutes : null;
    }

    private static boolean applies(Integer formType) {
        ApprovalTypeEnum type = ApprovalTypeEnum.ofCode(formType);
        return type == ApprovalTypeEnum.TRIP || type == ApprovalTypeEnum.BUSINESS_TRIP
                || type == ApprovalTypeEnum.OVERTIME;
    }

    private static Integer minutesOf(ApprovalFormEntity form, Map<String, Object> ext) {
        if (!applies(form.getFormType())) {
            return null;
        }
        LocalDate startDate = form.getStartDate();
        if (startDate == null) {
            return null;
        }
        LocalDate endDate = form.getEndDate() == null ? startDate : form.getEndDate();
        if (ApprovalTypeEnum.ofCode(form.getFormType()) == ApprovalTypeEnum.OVERTIME
                && !endDate.equals(startDate)) {
            return null;
        }
        return spanMinutesOf(form, ext);
    }

    /** 起止日期+时刻完整直差 (止日空 = 起日; 无时刻/非正差 null) */
    private static Integer spanMinutesOf(ApprovalFormEntity form, Map<String, Object> ext) {
        LocalDate startDate = form.getStartDate();
        LocalTime start = timeOf(ext.get(ApprovalAttendanceRuleTexts.EXT_KEY_START_TIME));
        LocalTime end = timeOf(ext.get(ApprovalAttendanceRuleTexts.EXT_KEY_END_TIME));
        if (startDate == null || start == null || end == null) {
            return null;
        }
        LocalDate endDate = form.getEndDate() == null ? startDate : form.getEndDate();
        long minutes = ChronoUnit.DAYS.between(startDate, endDate) * MINUTES_PER_DAY
                + end.toSecondOfDay() / 60 - start.toSecondOfDay() / 60;
        return minutes > 0 ? (int) minutes : null;
    }

    private static Map<String, Object> extOf(ApprovalFormEntity form) {
        return OaTexts.hasText(form.getExt())
                ? new LinkedHashMap<>(OaJsonb.readMap(form.getExt()))
                : new LinkedHashMap<>();
    }

    /** HH:mm 解析 (空/非法 null; 与服务端时刻闸同容错) */
    private static LocalTime timeOf(Object raw) {
        if (raw == null || !OaTexts.hasText(String.valueOf(raw))) {
            return null;
        }
        try {
            return LocalTime.parse(OaTexts.trim(String.valueOf(raw)));
        } catch (DateTimeParseException e) {
            // swallow-ok: HH:mm 容错解析, 非法折 null 由调用点决定不写分钟
            return null;
        }
    }
}