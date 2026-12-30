package com.jc.oa.demand.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.CommonErrorCode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;

/**
 * 需求统计/导出共用的月份参数原语: 解析 yyyy-MM、月窗口半开区间 [start, end)。
 *
 * <p>空参数 = 当月 (统计页缺省口径); 非法值出 COMMON-0001 —— 静默回落当月会让人
 * 以为筛过了 (照 ReportStatsService.parseMonth 同口径)。导出侧「空 = 不按月筛」由
 * 调用方先判空, 不走本类缺省。</p>
 */
public final class DemandMonthSupport {

    private DemandMonthSupport() {
    }

    /** 月份参数 → YearMonth (空 = 当月; 非法 COMMON-0001) */
    public static YearMonth of(String monthText) {
        String value = OaTexts.blankToNull(OaTexts.trim(monthText));
        if (value == null) {
            return YearMonth.from(OaTime.today());
        }
        try {
            return YearMonth.parse(value);
        } catch (DateTimeParseException e) {
            throw CommonErrorCode.VALIDATION_FAILED.of();
        }
    }

    /** 月窗口起点 (当月 1 日 00:00) */
    public static LocalDateTime start(YearMonth month) {
        return month.atDay(1).atStartOfDay();
    }

    /** 月窗口终点 (次月 1 日 00:00, 半开区间) */
    public static LocalDateTime end(YearMonth month) {
        return month.plusMonths(1).atDay(1).atStartOfDay();
    }

    /** 时刻落在 [start, end) 内 (null 恒 false) */
    public static boolean inWindow(LocalDateTime at, LocalDateTime start, LocalDateTime end) {
        return at != null && !at.isBefore(start) && at.isBefore(end);
    }
}