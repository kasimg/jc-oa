package com.jc.oa.report.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.ReportErrorCode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;

/**
 * 工作汇报周期口径单点 (纯静态, 零注入): 周期 = 当日 &lt;起点&gt; – 次日 &lt;起点&gt;。
 * 起点来自 sys_config {@code report.period_start} (缺行/空白回落默认 17:50, 形状非法炸
 * REPORT-1009 —— 口径错比静默漂移更早暴露); 统计与提交共用本类, 全公司一把尺。
 */
public final class ReportPeriodSupport {

    private ReportPeriodSupport() {
    }

    /** 周期起点解析 (sys_config 值 → LocalTime; 缺行/空白 = 默认) */
    public static LocalTime startTime(String configValue) {
        String value = OaTexts.blankToNull(OaTexts.trim(configValue));
        if (value == null) {
            return LocalTime.parse(ReportConstants.DEFAULT_PERIOD_START);
        }
        if (value.length() != ReportConstants.LEN_PERIOD_START) {
            throw ReportErrorCode.PERIOD_BAD.of();
        }
        try {
            return LocalTime.parse(value);
        } catch (DateTimeParseException e) {
            throw ReportErrorCode.PERIOD_BAD.of();
        }
    }

    /** 当下是否已过周期起点 (未过 = 昨天的周期还开着, 不提醒今天) */
    public static boolean isOpen(LocalDateTime now, LocalTime start) {
        return !now.toLocalTime().isBefore(start);
    }

    /** 当前开放周期的归属日 (起点前 = 昨天的周期还开着; 起点起 = 今天) */
    public static LocalDate currentPeriodDate(LocalDateTime now, LocalTime start) {
        return isOpen(now, start) ? now.toLocalDate() : now.toLocalDate().minusDays(1);
    }

    /** 周期开始时刻 */
    public static LocalDateTime periodStart(LocalDate periodDate, LocalTime start) {
        return periodDate.atTime(start);
    }

    /** 周期结束时刻 (次日起点; 过此点即「已关闭」, 计入应交) */
    public static LocalDateTime periodEnd(LocalDate periodDate, LocalTime start) {
        return periodDate.plusDays(1).atTime(start);
    }

    /** 周期是否已关闭 (窗口还在开着的不算缺交 —— 没到点先怨人, 统计就不服人) */
    public static boolean isClosed(LocalDateTime now, LocalDate periodDate, LocalTime start) {
        return !periodEnd(periodDate, start).isAfter(now);
    }
}
