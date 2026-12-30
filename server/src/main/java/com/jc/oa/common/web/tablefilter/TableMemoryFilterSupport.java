package com.jc.oa.common.web.tablefilter;

import com.jc.oa.common.web.tablefilter.TableFilterRegistry.ColumnDef;
import com.jc.oa.common.web.tablefilter.dto.TableColumnFilterRequest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 内存列表通用表头筛选与排序引擎 (供看板/台账/结算等后端导出服务复用, 与前端 tableFilter.ts 同口径)。
 */
public final class TableMemoryFilterSupport {

    /** 单列值提取器: 标量值 + 可选多值列表 + 可选文本检索值。 */
    public record ColumnAccessor<T>(
            Function<T, Object> scalarValue,
            Function<T, List<String>> multiValues,
            Function<T, String> textValue) {

        public static <T> ColumnAccessor<T> scalar(Function<T, Object> fn) {
            return new ColumnAccessor<>(fn, null, null);
        }

        public static <T> ColumnAccessor<T> multi(Function<T, List<String>> fn,
                Function<T, String> textFn) {
            return new ColumnAccessor<>(null, fn, textFn);
        }

        public static <T> ColumnAccessor<T> scalarWithText(Function<T, Object> scalarFn,
                Function<T, String> textFn) {
            return new ColumnAccessor<>(scalarFn, null, textFn);
        }
    }

    private TableMemoryFilterSupport() {
    }

    /** 先经白名单与字段 ACL 校验, 再对内存行集按 colFilters 过滤并按 sortKey/sortDir 排序。 */
    public static <T> List<T> filterAndSort(List<T> rows, TableFilterRegistry registry,
            Set<String> hiddenColumns, String colFiltersJson, String sortKey, String sortDir,
            Map<String, ColumnAccessor<T>> accessors) {
        TableFilterParams parsed = TableFilterParser.parseAndValidate(
                registry, hiddenColumns, colFiltersJson, sortKey, sortDir);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<T> filtered = filterRows(rows, registry, parsed.filters(), accessors);
        if (!parsed.hasSort()) {
            return filtered;
        }
        return sortRows(filtered, registry.get(parsed.sortKey()),
                accessors.get(parsed.sortKey()),
                TableFilterConstants.SORT_ASC.equals(parsed.sortDir()));
    }

    private static <T> List<T> filterRows(List<T> rows, TableFilterRegistry registry,
            Map<String, TableColumnFilterRequest> filters, Map<String, ColumnAccessor<T>> accessors) {
        if (filters == null || filters.isEmpty()) {
            return rows;
        }
        List<T> out = new ArrayList<>(rows.size());
        for (T row : rows) {
            if (matchesAll(row, registry, filters, accessors)) {
                out.add(row);
            }
        }
        return out;
    }

    private static <T> boolean matchesAll(T row, TableFilterRegistry registry,
            Map<String, TableColumnFilterRequest> filters, Map<String, ColumnAccessor<T>> accessors) {
        for (Map.Entry<String, TableColumnFilterRequest> entry : filters.entrySet()) {
            ColumnDef col = registry.get(entry.getKey());
            ColumnAccessor<T> acc = accessors.get(entry.getKey());
            if (col != null && acc != null
                    && !TableMemoryFilterEvalSupport.matchesColumn(row, col, acc, entry.getValue())) {
                return false;
            }
        }
        return true;
    }

    private static <T> List<T> sortRows(List<T> rows, ColumnDef sortCol,
            ColumnAccessor<T> acc, boolean asc) {
        if (sortCol == null || acc == null) {
            return rows;
        }
        List<T> sorted = new ArrayList<>(rows);
        Comparator<T> comparator = TableMemoryFilterEvalSupport.buildComparator(sortCol, acc, asc);
        sorted.sort(comparator);
        return sorted;
    }
}
