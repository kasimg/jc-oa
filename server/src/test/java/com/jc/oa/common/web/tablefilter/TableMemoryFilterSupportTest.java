package com.jc.oa.common.web.tablefilter;

import com.jc.oa.common.web.BizException;
import com.jc.oa.common.web.tablefilter.TableMemoryFilterSupport.ColumnAccessor;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * TableMemoryFilterSupport 纯单测: 验证多值/空白/严格不等号/按月区间/ACL 拦截/NULLS LAST 排序。
 */
class TableMemoryFilterSupportTest {

    private record DemoRow(String id, String month, List<String> tags, BigDecimal amount, String date) {
    }

    private static final TableFilterRegistry REGISTRY = TableFilterRegistry.builder()
            .textCol("id", "id")
            .monthCol("month", "month")
            .multiCol("tags", "tags")
            .numberCol("amount", "amount", Set.of("arPrice"))
            .dateCol("date", "date")
            .build();

    private static final Map<String, ColumnAccessor<DemoRow>> ACCESSORS = Map.of(
            "id", ColumnAccessor.scalar(DemoRow::id),
            "month", ColumnAccessor.scalar(DemoRow::month),
            "tags", ColumnAccessor.multi(DemoRow::tags, r -> String.join("、", r.tags())),
            "amount", ColumnAccessor.scalar(DemoRow::amount),
            "date", ColumnAccessor.scalar(DemoRow::date));

    private static final List<DemoRow> ROWS = List.of(
            new DemoRow("1", "2026-03", List.of("标注", "质检"), new BigDecimal("0.001"), "2026-03-10"),
            new DemoRow("2", "2026-04", List.of("审核"), BigDecimal.ZERO, "2026-04-02"),
            new DemoRow("3", "", List.of(), null, ""));

    @Test
    @DisplayName("支持严格不等号、MONTH YYYY-MM-DD 区间、多值拆值与空白筛选")
    void filtersAndSortsInMemory() {
        List<DemoRow> pos = TableMemoryFilterSupport.filterAndSort(
                ROWS, REGISTRY, Set.of(),
                "{\"amount\":{\"min\":\"0\",\"minExcl\":true},\"month\":{\"dateMode\":\"range\",\"min\":\"2026-03-01\",\"max\":\"2026-03-31\"}}",
                null, null, ACCESSORS);
        assertThat(pos).extracting(DemoRow::id).containsExactly("1");

        List<DemoRow> blankAndTag = TableMemoryFilterSupport.filterAndSort(
                ROWS, REGISTRY, Set.of(),
                "{\"tags\":{\"values\":[\"__BLANK__\",\"审核\"]}}",
                "amount", "desc", ACCESSORS);
        assertThat(blankAndTag).extracting(DemoRow::id).containsExactly("2", "3");
    }

    @Test
    @DisplayName("字段 ACL 隐藏列拦截与排序空值压后")
    void enforcesAclAndNullsLast() {
        assertThatThrownBy(() -> TableMemoryFilterSupport.filterAndSort(
                ROWS, REGISTRY, Set.of("arPrice"), "{\"amount\":{\"min\":\"0\"}}",
                null, null, ACCESSORS))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode().code())
                .isEqualTo("TF-1003");
    }
}
