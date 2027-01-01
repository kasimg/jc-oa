package com.jc.oa.hros.attendance.util;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 排班 Excel 矩阵导入解析工具: 日期表头识读 (YYYY-MM-DD / M/D, 年份按当前周期推断)
 * 与周期窗口 (所有排班制组统一上月 21 ~ 本月 20, 与排班页显示同口径)。
 */
public final class AttendanceScheduleImportParser {

    private static final Pattern MONTH_DAY =
            Pattern.compile("^([0-9]{1,2})[-./]([0-9]{1,2})$");

    private AttendanceScheduleImportParser() {
    }

    /** 当前显示周期窗口 (结束月标签 → 上月 21 ~ 本月 20) */
    public static LocalDate[] cycleWindow(YearMonth label) {
        return new LocalDate[]{label.minusMonths(1).atDay(21), label.atDay(20)};
    }

    /** 表头日期解析; 非法/非日期返回 null, 年份按周期推断并优先落窗口内 */
    public static LocalDate parseHeaderDate(String raw, YearMonth label) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            return null;
        }
        LocalDate iso = tryIso(text);
        if (iso != null) {
            return iso;
        }
        Matcher matcher = MONTH_DAY.matcher(text);
        if (!matcher.matches()) {
            return null;
        }
        return dateFromMonthDay(Integer.parseInt(matcher.group(1)),
                Integer.parseInt(matcher.group(2)), label);
    }

    private static LocalDate dateFromMonthDay(int month, int day, YearMonth label) {
        LocalDate[] window = cycleWindow(label);
        LocalDate fallback = null;
        for (int offset = -1; offset <= 1; offset++) {
            LocalDate candidate = safeDate(label.getYear() + offset, month, day);
            if (candidate == null) {
                continue;
            }
            if (!candidate.isBefore(window[0]) && !candidate.isAfter(window[1])) {
                return candidate;
            }
            if (fallback == null) {
                fallback = candidate;
            }
        }
        return fallback;
    }

    private static LocalDate safeDate(int year, int month, int day) {
        try {
            return LocalDate.of(year, month, day);
        } catch (RuntimeException e) {
            // swallow-ok: 非法表头日期（如 2/30）折 null 由调用方按键报错误行
            return null;
        }
    }

    private static LocalDate tryIso(String text) {
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            // swallow-ok: 非 ISO 词面折 null，调用方继续按 M/D 表头格式解析
            return null;
        }
    }

    /** 日/月词面 (模板表头, 如 12/21; 不带前导零) */
    public static String headerText(LocalDate date) {
        return date.getMonthValue() + "/" + date.getDayOfMonth();
    }

    /** 周期月标签 → 模板文件名 (YYYY-MM) */
    public static String monthText(YearMonth label) {
        return String.format("%04d-%02d", label.getYear(), label.getMonthValue());
    }
}
