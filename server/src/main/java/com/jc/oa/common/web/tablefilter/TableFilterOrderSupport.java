package com.jc.oa.common.web.tablefilter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 分页 ID 回表保序公共辅助 (防止各 QueryService 重复手写 Map 重排样板)。
 */
public final class TableFilterOrderSupport {

    private TableFilterOrderSupport() {
    }

    /** 按目标 id 列表顺序重排回表行集合。 */
    public static <T> List<T> orderedByIds(List<Long> ids, Collection<T> rows,
            Function<T, Long> idGetter) {
        if (ids == null || ids.isEmpty() || rows == null || rows.isEmpty()) {
            return List.of();
        }
        Map<Long, T> byId = new LinkedHashMap<>();
        for (T row : rows) {
            byId.put(idGetter.apply(row), row);
        }
        return orderedByIds(ids, byId);
    }

    /** 按目标 id 列表顺序重排已建索引映射。 */
    public static <T> List<T> orderedByIds(List<Long> ids, Map<Long, T> byId) {
        if (ids == null || ids.isEmpty() || byId == null || byId.isEmpty()) {
            return List.of();
        }
        List<T> ordered = new ArrayList<>(ids.size());
        for (Long id : ids) {
            T hit = byId.get(id);
            if (hit != null) {
                ordered.add(hit);
            }
        }
        return ordered;
    }
}
