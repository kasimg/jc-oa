package com.jc.oa.hros.personnel.util;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.personnel.PersonnelFieldTexts;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 工龄/司龄自动推算纯函数 (人事详情「基本信息」卡单源):
 * 文案沿用既有派生口径 —— 累计天数 <30 → N天；<360 → N个月（÷30）；否则 N年（÷360），向下取整。
 * 工龄来源 = 工作经历最早开始日（忽略空值与晚于今天的行），无有效经历由调用方回退 first_work_date。
 */
public final class PersonnelAgeUtils {

    private static final Pattern MANUAL_YEAR = Pattern.compile("(\\d+)(?:\\.\\d+)?\\s*年");

    private PersonnelAgeUtils() {
    }

    /** 起点 → 基准日 的三档展示文案 (任一端为空 → 空串; 起点晚于基准日按 0 天) */
    public static String format(LocalDate start, LocalDate refDate) {
        if (start == null || refDate == null) {
            return OaConstants.EMPTY;
        }
        long days = Math.max(ChronoUnit.DAYS.between(start, refDate), 0L);
        if (days < PersonnelFieldTexts.SERVICE_DAYS_LIMIT) {
            return String.format(PersonnelFieldTexts.SERVICE_DAYS, days);
        }
        if (days < PersonnelFieldTexts.SERVICE_MONTHS_LIMIT * PersonnelFieldTexts.SERVICE_DAYS_LIMIT) {
            return String.format(PersonnelFieldTexts.SERVICE_MONTHS,
                    days / PersonnelFieldTexts.SERVICE_DAYS_LIMIT);
        }
        return String.format(PersonnelFieldTexts.SERVICE_YEARS,
                days / (PersonnelFieldTexts.SERVICE_MONTHS_LIMIT
                        * PersonnelFieldTexts.SERVICE_DAYS_LIMIT));
    }

    /** 工作经历最早开始日: 忽略 null 与晚于 today 的行; 无有效行 → null */
    public static LocalDate earliestStart(List<LocalDate> starts, LocalDate today) {
        if (starts == null || today == null) {
            return null;
        }
        LocalDate earliest = null;
        for (LocalDate start : starts) {
            if (start == null || start.isAfter(today)) {
                continue;
            }
            if (earliest == null || start.isBefore(earliest)) {
                earliest = start;
            }
        }
        return earliest;
    }

    /** 年资档用工龄整年数 (与卡片自动口径同源): 起点到基准日累计天数 ÷ 360 向下取整; 空/未来起点 → 0 */
    public static int yearsByDays(LocalDate start, LocalDate refDate) {
        if (start == null || refDate == null) {
            return 0;
        }
        long days = Math.max(ChronoUnit.DAYS.between(start, refDate), 0L);
        return (int) (days / (PersonnelFieldTexts.SERVICE_MONTHS_LIMIT
                * PersonnelFieldTexts.SERVICE_DAYS_LIMIT));
    }

    /** 手改展示文案取「年」数 (如 3年6个月 → 3, 8年 → 8, 6个月/无年 → 0) */
    public static int manualYears(String manual) {
        if (manual == null) {
            return 0;
        }
        Matcher matcher = MANUAL_YEAR.matcher(manual);
        return matcher.find() ? OaTexts.intOr(matcher.group(1), 0) : 0;
    }
}