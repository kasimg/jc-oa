package com.jc.oa.hros.attendance.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterConstants;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterParser;
import com.jc.oa.common.web.tablefilter.dto.TableColumnFilterRequest;
import com.jc.oa.common.web.tablefilter.dto.TableFacetOptionView;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceView;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * 假期余额视图列表的内存筛选、排序与交叉分面聚合支撑 (承接流水派生列)。
 */
public final class AttendanceLeaveBalanceFilterSupport {

    private static final String COL_EMPLOYEE = "employeeName";
    private static final String COL_LEAVE_TYPE = "leaveType";
    private static final String COL_STAT_YEAR = "statYear";
    private static final String COL_GRANTED = "grantedDays";
    private static final String COL_USED = "usedDays";
    private static final String COL_REMAINING = "remaining";
    private static final String COL_REMARK = "remark";

    private static final Map<String, Function<AttendanceLeaveBalanceView, String>> RAW_EXTRACTORS = Map.of(
            COL_EMPLOYEE, r -> strOf(r.employeeId()),
            COL_LEAVE_TYPE, r -> strOf(r.leaveType()),
            COL_STAT_YEAR, r -> strOf(r.statYear()),
            COL_GRANTED, r -> decOf(r.grantedDays()),
            COL_USED, r -> decOf(r.usedDays()),
            COL_REMAINING, r -> decOf(r.remainingDays()),
            COL_REMARK, r -> OaTexts.text(r.remark()));

    private static String strOf(Object val) {
        return val == null ? "" : String.valueOf(val);
    }

    private static String decOf(BigDecimal val) {
        return val == null ? "" : val.stripTrailingZeros().toPlainString();
    }

    private AttendanceLeaveBalanceFilterSupport() {
    }

    /** 按表头条件过滤并排序假期余额视图行。 */
    public static List<AttendanceLeaveBalanceView> filterAndSort(
            List<AttendanceLeaveBalanceView> rows, TableFilterParams parsed) {
        List<AttendanceLeaveBalanceView> filtered = filterRows(rows, parsed.filters(), null);
        if (!parsed.hasSort()) {
            return filtered;
        }
        Comparator<AttendanceLeaveBalanceView> cmp = comparatorFor(parsed.sortKey(), parsed.sortDir());
        if (cmp == null) {
            return filtered;
        }
        List<AttendanceLeaveBalanceView> sorted = new ArrayList<>(filtered);
        sorted.sort(cmp);
        return sorted;
    }

    /** 计算指定列的交叉分面候选项 (跳过自身列条件, limit 硬封顶 200)。 */
    public static TableFacetResult computeFacets(List<AttendanceLeaveBalanceView> rows,
            TableFilterParams parsed, String facetCol, String facetKw, Integer limit) {
        List<AttendanceLeaveBalanceView> filtered = filterRows(rows, parsed.filters(), facetCol);
        Map<String, FacetBucket> buckets = new LinkedHashMap<>();
        for (AttendanceLeaveBalanceView row : filtered) {
            String rawVal = rawValue(row, facetCol);
            String val = OaTexts.hasText(rawVal) ? rawVal : TableFilterConstants.BLANK_VALUE;
            String label = TableFilterConstants.BLANK_VALUE.equals(val)
                    ? TableFilterConstants.BLANK_LABEL : displayLabel(row, facetCol, val);
            buckets.computeIfAbsent(val, k -> new FacetBucket(label)).increment();
        }
        List<TableFacetOptionView> matched = filterAndSortBuckets(buckets, facetKw);
        int clamped = TableFilterParser.clampLimit(limit);
        int totalDistinct = matched.size();
        List<TableFacetOptionView> limited = totalDistinct > clamped
                ? matched.subList(0, clamped) : matched;
        return new TableFacetResult(limited, totalDistinct, totalDistinct > limited.size());
    }

    private static List<AttendanceLeaveBalanceView> filterRows(List<AttendanceLeaveBalanceView> rows,
            Map<String, TableColumnFilterRequest> filters, String excludedCol) {
        if (filters == null || filters.isEmpty()) {
            return rows;
        }
        List<AttendanceLeaveBalanceView> out = new ArrayList<>();
        for (AttendanceLeaveBalanceView row : rows) {
            if (matchesAll(row, filters, excludedCol)) {
                out.add(row);
            }
        }
        return out;
    }

    private static boolean matchesAll(AttendanceLeaveBalanceView row,
            Map<String, TableColumnFilterRequest> filters, String excludedCol) {
        for (Map.Entry<String, TableColumnFilterRequest> entry : filters.entrySet()) {
            if (entry.getKey().equals(excludedCol)) {
                continue;
            }
            if (!matchesColumn(row, entry.getKey(), entry.getValue())) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesColumn(AttendanceLeaveBalanceView row, String colKey,
            TableColumnFilterRequest cond) {
        if (cond.values() != null && !cond.values().isEmpty() && !matchesValues(row, colKey, cond.values())) {
            return false;
        }
        if (OaTexts.hasText(cond.contains()) && !matchesContains(row, colKey, cond.contains())) {
            return false;
        }
        return matchesRange(row, colKey, cond.min(), cond.max());
    }

    private static boolean matchesValues(AttendanceLeaveBalanceView row, String colKey, List<String> values) {
        String raw = rawValue(row, colKey);
        if (!OaTexts.hasText(raw)) {
            return values.contains(TableFilterConstants.BLANK_VALUE);
        }
        if (isNumericCol(colKey)) {
            BigDecimal actual = numericValue(row, colKey);
            return actual != null && values.stream()
                    .filter(v -> !TableFilterConstants.BLANK_VALUE.equals(v))
                    .anyMatch(v -> actual.compareTo(new BigDecimal(v)) == 0);
        }
        return values.contains(raw);
    }

    private static boolean matchesContains(AttendanceLeaveBalanceView row, String colKey, String kw) {
        String lower = OaTexts.trim(kw).toLowerCase(Locale.ROOT);
        String raw = rawValue(row, colKey);
        String label = displayLabel(row, colKey, raw);
        return (OaTexts.hasText(label) && label.toLowerCase(Locale.ROOT).contains(lower))
                || (OaTexts.hasText(raw) && raw.toLowerCase(Locale.ROOT).contains(lower));
    }

    private static boolean matchesRange(AttendanceLeaveBalanceView row, String colKey,
            String min, String max) {
        if (!OaTexts.hasText(min) && !OaTexts.hasText(max)) {
            return true;
        }
        if (isNumericCol(colKey)) {
            BigDecimal val = numericValue(row, colKey);
            return val != null
                    && (!OaTexts.hasText(min) || val.compareTo(new BigDecimal(min)) >= 0)
                    && (!OaTexts.hasText(max) || val.compareTo(new BigDecimal(max)) <= 0);
        }
        String raw = rawValue(row, colKey);
        return OaTexts.hasText(raw)
                && (!OaTexts.hasText(min) || raw.compareTo(min) >= 0)
                && (!OaTexts.hasText(max) || raw.compareTo(max) <= 0);
    }

    private static List<TableFacetOptionView> filterAndSortBuckets(
            Map<String, FacetBucket> buckets, String facetKw) {
        String lower = OaTexts.hasText(facetKw) ? OaTexts.trim(facetKw).toLowerCase(Locale.ROOT) : "";
        List<TableFacetOptionView> items = new ArrayList<>();
        for (Map.Entry<String, FacetBucket> entry : buckets.entrySet()) {
            String value = entry.getKey();
            String label = entry.getValue().label;
            if (lower.isEmpty() || label.toLowerCase(Locale.ROOT).contains(lower)
                    || value.toLowerCase(Locale.ROOT).contains(lower)) {
                items.add(new TableFacetOptionView(value, label, entry.getValue().count));
            }
        }
        items.sort((a, b) -> {
            boolean aBlank = TableFilterConstants.BLANK_VALUE.equals(a.value());
            boolean bBlank = TableFilterConstants.BLANK_VALUE.equals(b.value());
            if (aBlank != bBlank) {
                return aBlank ? 1 : -1;
            }
            int cntCmp = Integer.compare(b.count(), a.count());
            return cntCmp != 0 ? cntCmp : a.value().compareTo(b.value());
        });
        return items;
    }

    private static Comparator<AttendanceLeaveBalanceView> comparatorFor(String colKey, String sortDir) {
        boolean desc = TableFilterConstants.SORT_DESC.equals(sortDir);
        return (a, b) -> {
            if (isNumericCol(colKey)) {
                return compareNullsLast(numericValue(a, colKey), numericValue(b, colKey), desc);
            }
            String la = displayLabel(a, colKey, rawValue(a, colKey));
            String lb = displayLabel(b, colKey, rawValue(b, colKey));
            return compareNullsLast(
                    OaTexts.hasText(la) ? la : null, OaTexts.hasText(lb) ? lb : null, desc);
        };
    }

    private static <T extends Comparable<T>> int compareNullsLast(T a, T b, boolean desc) {
        if (a == null && b == null) {
            return 0;
        }
        if (a == null) {
            return 1;
        }
        if (b == null) {
            return -1;
        }
        int cmp = a.compareTo(b);
        return desc ? -cmp : cmp;
    }

    private static boolean isNumericCol(String colKey) {
        return COL_STAT_YEAR.equals(colKey) || COL_GRANTED.equals(colKey)
                || COL_USED.equals(colKey) || COL_REMAINING.equals(colKey);
    }

    private static BigDecimal numericValue(AttendanceLeaveBalanceView row, String colKey) {
        return switch (colKey) {
            case COL_STAT_YEAR -> row.statYear() == null ? null : BigDecimal.valueOf(row.statYear());
            case COL_GRANTED -> row.grantedDays();
            case COL_USED -> row.usedDays();
            case COL_REMAINING -> row.remainingDays();
            default -> null;
        };
    }

    private static String rawValue(AttendanceLeaveBalanceView row, String colKey) {
        Function<AttendanceLeaveBalanceView, String> extractor = RAW_EXTRACTORS.get(colKey);
        return extractor == null ? "" : extractor.apply(row);
    }

    private static String displayLabel(AttendanceLeaveBalanceView row, String colKey, String raw) {
        return switch (colKey) {
            case COL_EMPLOYEE -> OaTexts.hasText(row.employeeName()) ? row.employeeName() : raw;
            case COL_LEAVE_TYPE -> OaTexts.hasText(row.leaveTypeText()) ? row.leaveTypeText() : raw;
            default -> raw;
        };
    }

    private static final class FacetBucket {
        private final String label;
        private int count;

        private FacetBucket(String label) {
            this.label = label;
        }

        private void increment() {
            this.count++;
        }
    }
}
