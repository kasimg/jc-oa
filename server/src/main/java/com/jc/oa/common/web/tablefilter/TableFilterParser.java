package com.jc.oa.common.web.tablefilter;

import com.fasterxml.jackson.core.type.TypeReference;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry.ColumnDef;
import com.jc.oa.common.web.tablefilter.dto.TableColumnFilterRequest;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 表头筛选 JSON、排序参数与分面列参数解析校验器 (严格 fail-closed)。
 */
public final class TableFilterParser {

    private static final TypeReference<LinkedHashMap<String, TableColumnFilterRequest>> FILTER_MAP_TYPE =
            new TypeReference<>() {
            };

    private TableFilterParser() {
    }

    /** 解析并校验 colFilters + sortKey + sortDir。 */
    public static TableFilterParams parseAndValidate(TableFilterRegistry registry,
            Set<String> hiddenColumns, String colFiltersJson, String sortKey, String sortDir) {
        Map<String, TableColumnFilterRequest> raw = parseRawFilters(colFiltersJson);
        Map<String, TableColumnFilterRequest> clean = new LinkedHashMap<>();
        for (Map.Entry<String, TableColumnFilterRequest> entry : raw.entrySet()) {
            ColumnDef col = requireAccessibleCol(registry, hiddenColumns, entry.getKey());
            TableColumnFilterRequest normalized = normalizeAndValidate(col, entry.getValue());
            if (normalized != null) {
                clean.put(col.key(), normalized);
            }
        }
        String[] sort = validateSort(registry, hiddenColumns, sortKey, sortDir);
        return new TableFilterParams(Collections.unmodifiableMap(clean), sort[0], sort[1]);
    }

    /** 校验分面目标列并返回白名单列定义。 */
    public static ColumnDef validateFacetCol(TableFilterRegistry registry,
            Set<String> hiddenColumns, String facetCol) {
        if (!OaTexts.hasText(facetCol)) {
            throw TableFilterErrorCode.TABLE_FILTER_FACET_COL_REQUIRED.of();
        }
        return requireAccessibleCol(registry, hiddenColumns, OaTexts.trim(facetCol));
    }

    /** 分面条数上限钳位 (默认 200, 硬封顶 200)。 */
    public static int clampLimit(Integer limit) {
        if (limit == null || limit <= 0) {
            return TableFilterConstants.DEFAULT_FACET_LIMIT;
        }
        return Math.min(limit, TableFilterConstants.MAX_FACET_LIMIT);
    }

    private static ColumnDef requireAccessibleCol(TableFilterRegistry registry,
            Set<String> hiddenColumns, String colKey) {
        ColumnDef col = registry.get(colKey);
        if (col == null) {
            throw TableFilterErrorCode.TABLE_FILTER_COL_INVALID.of(OaTexts.text(colKey));
        }
        if (registry.isHidden(col, hiddenColumns)) {
            throw TableFilterErrorCode.TABLE_FILTER_COL_FORBIDDEN.of(col.key());
        }
        return col;
    }

    private static Map<String, TableColumnFilterRequest> parseRawFilters(String colFiltersJson) {
        if (!OaTexts.hasText(colFiltersJson)) {
            return Map.of();
        }
        try {
            Map<String, TableColumnFilterRequest> parsed =
                    OaJsonb.mapper().readValue(colFiltersJson, FILTER_MAP_TYPE);
            return parsed == null ? Map.of() : parsed;
        } catch (Exception e) {
            throw TableFilterErrorCode.TABLE_FILTER_JSON_INVALID.of();
        }
    }

    private static String[] validateSort(TableFilterRegistry registry,
            Set<String> hiddenColumns, String sortKey, String sortDir) {
        String key = OaTexts.trim(sortKey);
        String dir = OaTexts.trim(sortDir);
        if (!OaTexts.hasText(key) && !OaTexts.hasText(dir)) {
            return new String[] {"", ""};
        }
        if (!OaTexts.hasText(key)) {
            throw TableFilterErrorCode.TABLE_FILTER_SORT_INVALID.of(dir);
        }
        ColumnDef col = requireAccessibleCol(registry, hiddenColumns, key);
        if (!OaTexts.hasText(dir)) {
            return new String[] {"", ""};
        }
        if (!TableFilterConstants.SORT_ASC.equals(dir) && !TableFilterConstants.SORT_DESC.equals(dir)) {
            throw TableFilterErrorCode.TABLE_FILTER_SORT_INVALID.of(dir);
        }
        return new String[] {col.key(), dir};
    }

    private static TableColumnFilterRequest normalizeAndValidate(ColumnDef col,
            TableColumnFilterRequest raw) {
        if (raw == null) {
            return null;
        }
        String mode = TableFilterValueValidator.validateDateMode(col, raw.dateMode());
        List<String> values = cleanValuesForMode(raw.values(), mode);
        String contains = trimOrNull(raw.contains());
        String min = boundForMode(mode, raw.min());
        String max = boundForMode(mode, raw.max());
        if (isFilterEmpty(values, contains, min, max)) {
            return null;
        }
        TableFilterValueValidator.validateTypedValues(col, values, min, max, mode);
        boolean isMonth = col.kind() == TableColumnKindEnum.MONTH;
        String finalMin = isMonth ? TableFilterValueValidator.normalizeMonthBound(col, min) : min;
        String finalMax = isMonth ? TableFilterValueValidator.normalizeMonthBound(col, max) : max;
        return new TableColumnFilterRequest(
                values.isEmpty() ? null : values, contains, finalMin, finalMax, mode,
                finalMin == null ? null : raw.minExcl(), finalMax == null ? null : raw.maxExcl());
    }

    private static String boundForMode(String mode, String rawVal) {
        return TableFilterConstants.DATE_MODE_MONTH.equals(mode) ? null : trimOrNull(rawVal);
    }

    private static boolean isFilterEmpty(List<String> values, String contains, String min, String max) {
        return values.isEmpty() && contains == null && min == null && max == null;
    }

    private static List<String> cleanValuesForMode(List<String> raw, String mode) {
        if (TableFilterConstants.DATE_MODE_RANGE.equals(mode) || raw == null || raw.isEmpty()) {
            return List.of();
        }
        return raw.stream().filter(OaTexts::hasText).map(String::trim).distinct().toList();
    }

    private static String trimOrNull(String val) {
        return OaTexts.hasText(val) ? OaTexts.trim(val) : null;
    }
}
