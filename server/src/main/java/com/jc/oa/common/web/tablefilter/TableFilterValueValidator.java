package com.jc.oa.common.web.tablefilter;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry.ColumnDef;
import java.math.BigDecimal;
import java.util.List;

/**
 * 表头筛选列值与区间边界类型校验器。
 */
final class TableFilterValueValidator {

    private TableFilterValueValidator() {
    }

    static void validateTypedValues(ColumnDef col, List<String> values,
            String min, String max, String mode) {
        switch (col.kind()) {
            case INT_DICT -> {
                rejectRangeBounds(col, min, max);
                values.forEach(v -> requireInt(col, v));
            }
            case LONG_DICT -> {
                rejectRangeBounds(col, min, max);
                values.forEach(v -> requireLong(col, v));
            }
            case DATE -> validateDateBoundsAndValues(col, values, min, max, mode);
            case MONTH -> validateMonthBoundsAndValues(col, values, min, max);
            case NUMBER -> validateNumberBoundsAndValues(col, values, min, max);
            default -> rejectRangeBounds(col, min, max);
        }
    }

    /** 归一化 MONTH 列的区间边界: 支持 YYYY-MM 或 YYYY-MM-DD (截断前 7 位)。 */
    static String normalizeMonthBound(ColumnDef col, String val) {
        if (val == null) {
            return null;
        }
        if (TableFilterConstants.BLANK_VALUE.equals(val)) {
            throw TableFilterErrorCode.TABLE_FILTER_VALUE_INVALID.of(col.key(), val);
        }
        if (TableFilterConstants.MONTH_PATTERN.matcher(val).matches()) {
            return val;
        }
        if (OaTime.parseDate(val) != null) {
            return val.substring(0, 7);
        }
        throw TableFilterErrorCode.TABLE_FILTER_VALUE_INVALID.of(col.key(), val);
    }

    private static void rejectRangeBounds(ColumnDef col, String min, String max) {
        if (min != null) {
            throw TableFilterErrorCode.TABLE_FILTER_VALUE_INVALID.of(col.key(), min);
        }
        if (max != null) {
            throw TableFilterErrorCode.TABLE_FILTER_VALUE_INVALID.of(col.key(), max);
        }
    }

    static String validateDateMode(ColumnDef col, String rawMode) {
        String mode = OaTexts.hasText(rawMode) ? OaTexts.trim(rawMode) : null;
        if (mode == null) {
            return null;
        }
        if (!TableFilterConstants.DATE_MODE_RANGE.equals(mode)
                && !TableFilterConstants.DATE_MODE_MONTH.equals(mode)) {
            throw TableFilterErrorCode.TABLE_FILTER_VALUE_INVALID.of(col.key(), mode);
        }
        return mode;
    }

    private static void validateDateBoundsAndValues(ColumnDef col, List<String> values,
            String min, String max, String mode) {
        requireDateBound(col, min);
        requireDateBound(col, max);
        for (String val : values) {
            validateDateValue(col, val, mode);
        }
    }

    private static void validateMonthBoundsAndValues(ColumnDef col, List<String> values,
            String min, String max) {
        normalizeMonthBound(col, min);
        normalizeMonthBound(col, max);
        for (String val : values) {
            requireMonth(col, val);
        }
    }

    private static void validateNumberBoundsAndValues(ColumnDef col, List<String> values,
            String min, String max) {
        requireDecimalBound(col, min);
        requireDecimalBound(col, max);
        for (String val : values) {
            requireDecimal(col, val);
        }
    }

    private static void requireInt(ColumnDef col, String val) {
        if (TableFilterConstants.BLANK_VALUE.equals(val)) {
            return;
        }
        try {
            Integer.parseInt(val);
        } catch (NumberFormatException e) {
            throw TableFilterErrorCode.TABLE_FILTER_VALUE_INVALID.of(col.key(), val);
        }
    }

    private static void requireLong(ColumnDef col, String val) {
        if (TableFilterConstants.BLANK_VALUE.equals(val)) {
            return;
        }
        try {
            Long.parseLong(val);
        } catch (NumberFormatException e) {
            throw TableFilterErrorCode.TABLE_FILTER_VALUE_INVALID.of(col.key(), val);
        }
    }

    private static void requireDateBound(ColumnDef col, String val) {
        if (val == null) {
            return;
        }
        if (TableFilterConstants.BLANK_VALUE.equals(val) || OaTime.parseDate(val) == null) {
            throw TableFilterErrorCode.TABLE_FILTER_VALUE_INVALID.of(col.key(), val);
        }
    }

    private static void validateDateValue(ColumnDef col, String val, String mode) {
        if (TableFilterConstants.BLANK_VALUE.equals(val)) {
            return;
        }
        if (TableFilterConstants.DATE_MODE_MONTH.equals(mode)) {
            requireMonth(col, val);
            return;
        }
        if (!TableFilterConstants.MONTH_PATTERN.matcher(val).matches() && OaTime.parseDate(val) == null) {
            throw TableFilterErrorCode.TABLE_FILTER_VALUE_INVALID.of(col.key(), val);
        }
    }

    private static void requireMonth(ColumnDef col, String val) {
        if (val == null || TableFilterConstants.BLANK_VALUE.equals(val)) {
            return;
        }
        if (!TableFilterConstants.MONTH_PATTERN.matcher(val).matches()) {
            throw TableFilterErrorCode.TABLE_FILTER_VALUE_INVALID.of(col.key(), val);
        }
    }

    private static void requireDecimalBound(ColumnDef col, String val) {
        if (val == null) {
            return;
        }
        if (TableFilterConstants.BLANK_VALUE.equals(val)) {
            throw TableFilterErrorCode.TABLE_FILTER_VALUE_INVALID.of(col.key(), val);
        }
        requireDecimal(col, val);
    }

    private static void requireDecimal(ColumnDef col, String val) {
        if (val == null || TableFilterConstants.BLANK_VALUE.equals(val)) {
            return;
        }
        try {
            new BigDecimal(val);
        } catch (NumberFormatException e) {
            throw TableFilterErrorCode.TABLE_FILTER_VALUE_INVALID.of(col.key(), val);
        }
    }
}
