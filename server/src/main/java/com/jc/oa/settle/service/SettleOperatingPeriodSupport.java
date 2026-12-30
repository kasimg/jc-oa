package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.SettleOperatingConstants;
import com.jc.oa.settle.mapping.SettleMapping;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 经营分析统计期解析 (ticket 08): 月/季/年/自定义区间/项目全周期 + 同比(年移位)与环比(上一等长期间)窗口。
 * 非法格式或起止倒挂 STL-0005; 全周期窗口的实际起止由数据边界回填 (PeriodSpec.fullPeriod=true)。
 */
@Component
class SettleOperatingPeriodSupport {

    /** 统计期: from/to 为 YYYY-MM (含端点), months 为逐月列表; fullPeriod = 项目全周期 */
    record PeriodSpec(String type, String from, String to, List<String> months, boolean fullPeriod) {

        static PeriodSpec ofWindow(String from, String to) {
            return new PeriodSpec(SettleOperatingConstants.PERIOD_CUSTOM, from, to, monthsOf(from, to),
                    false);
        }

        LocalDate fromStart() {
            return YearMonth.parse(from).atDay(1);
        }

        LocalDate toEnd() {
            return YearMonth.parse(to).atEndOfMonth();
        }
    }

    /** 期间入参归一: month 优先 (季/年以其所在季/年), 自定义用 from/to, 缺省当月 */
    PeriodSpec resolve(String typeRaw, String monthRaw, String fromRaw, String toRaw) {
        String from = OaTexts.trim(fromRaw);
        String to = OaTexts.trim(toRaw);
        String type = typeOf(typeRaw, from, to);
        return specOf(type, anchorMonth(monthRaw, from, to), from, to);
    }

    private static String typeOf(String typeRaw, String from, String to) {
        String type = OaTexts.trim(typeRaw).toLowerCase();
        if (!type.isEmpty()) {
            return type;
        }
        return !from.isEmpty() || !to.isEmpty() ? SettleOperatingConstants.PERIOD_CUSTOM
                : SettleOperatingConstants.PERIOD_MONTH;
    }

    private PeriodSpec specOf(String type, String month, String from, String to) {
        return switch (type) {
            case SettleOperatingConstants.PERIOD_MONTH -> monthSpec(month);
            case SettleOperatingConstants.PERIOD_QUARTER -> quarterSpec(month);
            case SettleOperatingConstants.PERIOD_YEAR -> yearSpec(month);
            case SettleOperatingConstants.PERIOD_CUSTOM -> customSpec(from, to);
            case SettleOperatingConstants.PERIOD_PROJECT -> new PeriodSpec(type, "", "",
                    List.of(), true);
            default -> throw SettleErrorCode.FORM_INVALID.of();
        };
    }

    /** 全周期窗口回填数据边界 (无数据时以当月兜底, 结果集自然为空) */
    PeriodSpec withBounds(PeriodSpec spec, String minMonth, String maxMonth) {
        if (!spec.fullPeriod()) {
            return spec;
        }
        String from = OaTexts.hasText(minMonth) ? minMonth : OaTime.today().format(OaTime.MONTH);
        String to = OaTexts.hasText(maxMonth) ? maxMonth : from;
        return new PeriodSpec(spec.type(), from, to, monthsOf(from, to), true);
    }

    /** 单月窗口 (趋势按自然月拆点) */
    PeriodSpec singleMonth(String month) {
        return monthSpec(month);
    }

    /** 异常判定基准日: asOf 缺省今天; 非法格式 STL-0005 */
    LocalDate asOf(String raw) {
        String value = OaTexts.trim(raw);
        if (value.isEmpty()) {
            return OaTime.today();
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
    }

    /** 环比窗口: 紧邻的等长上月数区间; 全周期无环比返回 null */
    PeriodSpec previous(PeriodSpec spec) {
        if (spec.fullPeriod()) {
            return null;
        }
        int len = spec.months().size();
        YearMonth from = YearMonth.parse(spec.from()).minusMonths(len);
        YearMonth to = YearMonth.parse(spec.to()).minusMonths(len);
        return new PeriodSpec(spec.type(), from.toString(), to.toString(), monthsOf(from.toString(),
                to.toString()), false);
    }

    /** 同比窗口: 同期间前移 12 个月; 全周期无同比返回 null */
    PeriodSpec yearAgo(PeriodSpec spec) {
        if (spec.fullPeriod()) {
            return null;
        }
        YearMonth from = YearMonth.parse(spec.from()).minusMonths(12);
        YearMonth to = YearMonth.parse(spec.to()).minusMonths(12);
        return new PeriodSpec(spec.type(), from.toString(), to.toString(), monthsOf(from.toString(),
                to.toString()), false);
    }

    private static String anchorMonth(String monthRaw, String from, String to) {
        String month = OaTexts.trim(monthRaw);
        if (OaTexts.hasText(month)) {
            requireMonth(month);
            return month;
        }
        if (OaTexts.hasText(from)) {
            requireMonth(from);
            return from;
        }
        if (OaTexts.hasText(to)) {
            requireMonth(to);
            return to;
        }
        return OaTime.today().format(OaTime.MONTH);
    }

    private static PeriodSpec monthSpec(String month) {
        requireMonth(month);
        return new PeriodSpec(SettleOperatingConstants.PERIOD_MONTH, month, month, List.of(month),
                false);
    }

    private static PeriodSpec quarterSpec(String anchor) {
        YearMonth m = YearMonth.parse(anchor);
        int startMonth = ((m.getMonthValue() - 1) / 3) * 3 + 1;
        String from = YearMonth.of(m.getYear(), startMonth).toString();
        String to = YearMonth.of(m.getYear(), startMonth + 2).toString();
        return new PeriodSpec(SettleOperatingConstants.PERIOD_QUARTER, from, to, monthsOf(from, to),
                false);
    }

    private static PeriodSpec yearSpec(String anchor) {
        String year = anchor.substring(0, 4);
        String from = year + "-01";
        String to = year + "-12";
        return new PeriodSpec(SettleOperatingConstants.PERIOD_YEAR, from, to, monthsOf(from, to),
                false);
    }

    private static PeriodSpec customSpec(String from, String to) {
        requireMonth(from);
        requireMonth(to);
        if (from.compareTo(to) > 0) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return new PeriodSpec(SettleOperatingConstants.PERIOD_CUSTOM, from, to, monthsOf(from, to),
                false);
    }

    private static void requireMonth(String month) {
        if (!SettleMapping.monthOk(month)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
    }

    static List<String> monthsOf(String from, String to) {
        List<String> out = new ArrayList<>();
        YearMonth end = YearMonth.parse(to);
        for (YearMonth cur = YearMonth.parse(from); !cur.isAfter(end); cur = cur.plusMonths(1)) {
            out.add(cur.toString());
        }
        return out;
    }

    static boolean within(LocalDate date, PeriodSpec spec) {
        return date != null && !date.isBefore(spec.fromStart()) && !date.isAfter(spec.toEnd());
    }

    static String monthOf(LocalDate date) {
        return date == null ? "" : date.format(OaTime.MONTH);
    }
}
