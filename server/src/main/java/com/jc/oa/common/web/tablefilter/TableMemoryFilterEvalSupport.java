package com.jc.oa.common.web.tablefilter;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry.ColumnDef;
import com.jc.oa.common.web.tablefilter.TableMemoryFilterSupport.ColumnAccessor;
import com.jc.oa.common.web.tablefilter.dto.TableColumnFilterRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 内存列表单元格条件匹配与排序比较器辅助 (与 TableMemoryFilterSupport 拆分控长与复杂度)。
 */
final class TableMemoryFilterEvalSupport {

    private static final Pattern MULTI_SPLIT = Pattern.compile("[、,，]+");
    private static final String DASH = "—";
    private static final int MONTH_LEN = 7;

    private TableMemoryFilterEvalSupport() {
    }

    static <T> boolean matchesColumn(T row, ColumnDef col, ColumnAccessor<T> acc,
            TableColumnFilterRequest cond) {
        if (OaTexts.hasText(cond.contains()) && !matchesContains(row, col, acc, cond.contains())) {
            return false;
        }
        if (col.kind() == TableColumnKindEnum.NUMBER) {
            return matchesNumber(row, acc, cond);
        }
        if (col.kind() == TableColumnKindEnum.DATE || col.kind() == TableColumnKindEnum.MONTH) {
            return matchesDateOrMonth(row, col, acc, cond);
        }
        if (cond.values() != null && !cond.values().isEmpty()) {
            return matchesValues(row, col, acc, cond.values());
        }
        return true;
    }

    static <T> Comparator<T> buildComparator(ColumnDef col, ColumnAccessor<T> acc, boolean asc) {
        int dir = asc ? 1 : -1;
        return (a, b) -> {
            String sa = rawScalarString(a, acc);
            String sb = rawScalarString(b, acc);
            boolean ba = isBlank(sa);
            boolean bb = isBlank(sb);
            if (ba || bb) {
                return Boolean.compare(ba, bb);
            }
            return compareNonBlank(col, sa, sb) * dir;
        };
    }

    private static <T> boolean matchesContains(T row, ColumnDef col, ColumnAccessor<T> acc,
            String rawKw) {
        String text = resolveContainsText(row, col, acc);
        return text.toLowerCase(Locale.ROOT).contains(OaTexts.trim(rawKw).toLowerCase(Locale.ROOT));
    }

    private static <T> String resolveContainsText(T row, ColumnDef col, ColumnAccessor<T> acc) {
        if (acc.textValue() != null) {
            return OaTexts.text(acc.textValue().apply(row));
        }
        if (acc.multiValues() != null) {
            List<String> items = acc.multiValues().apply(row);
            return items == null ? "" : String.join(" ", items);
        }
        String scalar = rawScalarString(row, acc);
        if (isBlank(scalar)) {
            return "";
        }
        return col.labelResolver() != null ? OaTexts.text(col.labelResolver().apply(scalar)) : scalar;
    }

    private static <T> boolean matchesNumber(T row, ColumnAccessor<T> acc,
            TableColumnFilterRequest cond) {
        if (!OaTexts.hasText(cond.min()) && !OaTexts.hasText(cond.max())) {
            return true;
        }
        BigDecimal val = toDecimal(acc.scalarValue() == null ? null : acc.scalarValue().apply(row));
        if (val == null) {
            return false;
        }
        return matchesBound(val, cond.min(), Boolean.TRUE.equals(cond.minExcl()), true)
                && matchesBound(val, cond.max(), Boolean.TRUE.equals(cond.maxExcl()), false);
    }

    private static boolean matchesBound(BigDecimal val, String raw, boolean excl, boolean isMin) {
        BigDecimal bound = OaTexts.hasText(raw) ? toDecimal(raw) : null;
        if (bound == null) {
            return true;
        }
        int cmp = val.compareTo(bound);
        if (isMin) {
            return excl ? cmp > 0 : cmp >= 0;
        }
        return excl ? cmp < 0 : cmp <= 0;
    }

    private static <T> boolean matchesDateOrMonth(T row, ColumnDef col, ColumnAccessor<T> acc,
            TableColumnFilterRequest cond) {
        String mode = OaTexts.hasText(cond.dateMode()) ? cond.dateMode()
                : (cond.values() != null && !cond.values().isEmpty()
                        ? TableFilterConstants.DATE_MODE_MONTH : TableFilterConstants.DATE_MODE_RANGE);
        if (TableFilterConstants.DATE_MODE_MONTH.equals(mode)) {
            return cond.values() == null || cond.values().isEmpty()
                    || cond.values().contains(monthToken(rawScalarString(row, acc)));
        }
        if (!OaTexts.hasText(cond.min()) && !OaTexts.hasText(cond.max())) {
            return true;
        }
        return matchesDateRange(col, rawScalarString(row, acc), cond.min(), cond.max());
    }

    private static boolean matchesDateRange(ColumnDef col, String scalar, String minRaw, String maxRaw) {
        if (isBlank(scalar)) {
            return false;
        }
        if (col.kind() == TableColumnKindEnum.MONTH) {
            String m = monthToken(scalar);
            if (TableFilterConstants.BLANK_VALUE.equals(m)) {
                return false;
            }
            boolean okMin = !OaTexts.hasText(minRaw) || m.compareTo(minRaw.substring(0, MONTH_LEN)) >= 0;
            boolean okMax = !OaTexts.hasText(maxRaw) || m.compareTo(maxRaw.substring(0, MONTH_LEN)) <= 0;
            return okMin && okMax;
        }
        LocalDate d = OaTime.parseDate(scalar);
        if (d == null) {
            return false;
        }
        LocalDate minD = OaTexts.hasText(minRaw) ? OaTime.parseDate(minRaw) : null;
        LocalDate maxD = OaTexts.hasText(maxRaw) ? OaTime.parseDate(maxRaw) : null;
        return (minD == null || !d.isBefore(minD)) && (maxD == null || !d.isAfter(maxD));
    }

    private static <T> boolean matchesValues(T row, ColumnDef col, ColumnAccessor<T> acc,
            List<String> expected) {
        Set<String> rowVals = extractRowValues(row, col, acc);
        return expected.stream().anyMatch(rowVals::contains);
    }

    private static <T> Set<String> extractRowValues(T row, ColumnDef col, ColumnAccessor<T> acc) {
        if (acc.multiValues() != null) {
            return normalizeTokens(acc.multiValues().apply(row));
        }
        String scalar = rawScalarString(row, acc);
        if (isBlank(scalar)) {
            return Set.of(TableFilterConstants.BLANK_VALUE);
        }
        return col.kind() == TableColumnKindEnum.MULTI
                ? normalizeTokens(List.of(MULTI_SPLIT.split(scalar)))
                : Set.of(scalar);
    }

    private static Set<String> normalizeTokens(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return Set.of(TableFilterConstants.BLANK_VALUE);
        }
        Set<String> out = new LinkedHashSet<>();
        for (String item : raw) {
            String trimmed = item == null ? "" : item.trim();
            if (!trimmed.isEmpty() && !DASH.equals(trimmed)) {
                out.add(trimmed);
            }
        }
        return out.isEmpty() ? Set.of(TableFilterConstants.BLANK_VALUE) : out;
    }

    private static int compareNonBlank(ColumnDef col, String sa, String sb) {
        if (col.kind() == TableColumnKindEnum.NUMBER) {
            BigDecimal da = toDecimal(sa);
            BigDecimal db = toDecimal(sb);
            if (da == null || db == null) {
                return Boolean.compare(da == null, db == null);
            }
            return da.compareTo(db);
        }
        return sa.compareTo(sb);
    }

    private static <T> String rawScalarString(T row, ColumnAccessor<T> acc) {
        Object val = acc.scalarValue() != null ? acc.scalarValue().apply(row)
                : (acc.textValue() != null ? acc.textValue().apply(row) : null);
        return val == null ? "" : String.valueOf(val).trim();
    }

    private static String monthToken(String scalar) {
        if (isBlank(scalar)) {
            return TableFilterConstants.BLANK_VALUE;
        }
        return scalar.length() >= MONTH_LEN ? scalar.substring(0, MONTH_LEN) : scalar;
    }

    private static BigDecimal toDecimal(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof BigDecimal bd) {
            return bd;
        }
        String s = String.valueOf(raw).trim().replace(",", "").replace("¥", "").replace("元", "");
        if (s.isEmpty() || DASH.equals(s)) {
            return null;
        }
        return OaTexts.num(s);
    }

    private static boolean isBlank(String val) {
        return val == null || val.trim().isEmpty() || DASH.equals(val.trim());
    }
}
