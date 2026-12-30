package com.jc.oa.common.web.tablefilter;

import com.jc.oa.common.web.BizException;
import com.jc.oa.common.web.tablefilter.dto.TableColumnFilterRequest;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 公共列筛选/排序/分面解析与白名单校验纯单测:
 * 覆盖白名单拦截、注入防御、ACL 隐藏列拦截、日期/数值/空值解析与三态排序口径。
 */
class TableFilterParserTest {

    private static final TableFilterRegistry REGISTRY = TableFilterRegistry.builder()
            .textCol("empNo", "e.emp_no")
            .textCol("mobile", "e.mobile", Set.of("mobile"))
            .intDictCol("status", "e.work_status", null, null, Set.of("workStatus"))
            .longDictCol("department", "e.department_id", "d.name", null, null, Set.of("depId", "depName"))
            .dateCol("hireDate", "e.hire_date")
            .monthCol("period", "e.period_month")
            .numberCol("amount", "e.amount")
            .multiCol("tags", "e.tags", Set.of("tags"))
            .textCol("credentials", "e.credentials_no", Set.of("credentialsType", "credentialsNo"))
            .build();

    @Test
    @DisplayName("空参数与空筛选对象自动归一化为空条件与默认序")
    void blankInputsNormalizeToEmpty() {
        TableFilterParams params = TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "  ", "", "");
        assertThat(params.filters()).isEmpty();
        assertThat(params.hasSort()).isFalse();

        TableFilterParams emptyCond = TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"empNo\":{\"values\":[],\"contains\":\"  \"}}", "empNo", "");
        assertThat(params.filters()).isEmpty();
        assertThat(emptyCond.filters()).isEmpty();
        assertThat(emptyCond.hasSort()).isFalse();
    }

    @Test
    @DisplayName("未知列与 SQL 注入企图在筛选、排序、分面三入口一律拦截")
    void rejectsUnknownAndInjectionKeys() {
        assertErrorCode("TF-1002", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"empNo;DROP TABLE x\":{}}", null, null));
        assertErrorCode("TF-1002", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), null, "1=1;DROP", "asc"));
        assertErrorCode("TF-1002", () -> TableFilterParser.validateFacetCol(
                REGISTRY, Set.of(), "bad_col"));
        assertErrorCode("TF-1006", () -> TableFilterParser.validateFacetCol(
                REGISTRY, Set.of(), " "));
    }

    @Test
    @DisplayName("字段 ACL 隐藏列在筛选、排序、分面三入口统一拦截 (含关联 DTO 字段别名)")
    void rejectsAclHiddenColumns() {
        Set<String> hidden = Set.of("mobile", "credentialsNo", "depName");
        assertErrorCode("TF-1003", () -> TableFilterParser.parseAndValidate(
                REGISTRY, hidden, "{\"mobile\":{\"contains\":\"138\"}}", null, null));
        assertErrorCode("TF-1003", () -> TableFilterParser.parseAndValidate(
                REGISTRY, hidden, "{\"credentials\":{\"values\":[\"__BLANK__\"]}}", null, null));
        assertErrorCode("TF-1003", () -> TableFilterParser.parseAndValidate(
                REGISTRY, hidden, null, "department", "asc"));
        assertErrorCode("TF-1003", () -> TableFilterParser.validateFacetCol(
                REGISTRY, hidden, "credentials"));
        assertErrorCode("TF-1003", () -> TableFilterParser.validateFacetCol(
                REGISTRY, hidden, "department"));
    }

    @Test
    @DisplayName("非法 JSON、非法排序方向、非法日期/数值区间一律 fail-closed")
    void rejectsMalformedJsonAndInvalidBounds() {
        assertErrorCode("TF-1001", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{bad json", null, null));
        assertErrorCode("TF-1004", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), null, "empNo", "up"));
        assertErrorCode("TF-1004", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), null, "", "asc"));
        assertErrorCode("TF-1005", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"hireDate\":{\"dateMode\":\"range\",\"min\":\"2026-13-01\"}}", null, null));
        assertErrorCode("TF-1005", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"hireDate\":{\"dateMode\":\"month\",\"values\":[\"2026/01\"]}}", null, null));
        assertErrorCode("TF-1005", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"amount\":{\"min\":\"not-a-num\"}}", null, null));
        assertErrorCode("TF-1005", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"status\":{\"values\":[\"abc\"]}}", null, null));
        // __BLANK__ 不能作为区间边界 min/max
        assertErrorCode("TF-1005", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"amount\":{\"min\":\"__BLANK__\"}}", null, null));
        assertErrorCode("TF-1005", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"hireDate\":{\"dateMode\":\"range\",\"max\":\"__BLANK__\"}}", null, null));
        assertErrorCode("TF-1005", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"period\":{\"dateMode\":\"range\",\"min\":\"__BLANK__\"}}", null, null));
        // 非区间列禁止传入 min/max
        assertErrorCode("TF-1005", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"status\":{\"min\":\"1\"}}", null, null));
        assertErrorCode("TF-1005", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"department\":{\"max\":\"99\"}}", null, null));
        assertErrorCode("TF-1005", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"empNo\":{\"min\":\"A\"}}", null, null));
        assertErrorCode("TF-1005", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"tags\":{\"max\":\"Z\"}}", null, null));
    }

    @Test
    @DisplayName("MONTH 列接收 YYYY-MM-DD 区间边界自动归一化为 YYYY-MM, 并保留数值严格不等号标记")
    void normalizesMonthDateBoundsAndExclFlags() {
        String json = """
                {
                  "period": {"dateMode": "range", "min": "2026-03-01", "max": "2026-03-31"},
                  "amount": {"min": "0", "minExcl": true, "max": "100", "maxExcl": false}
                }
                """;
        TableFilterParams params = TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), json, null, null);
        TableColumnFilterRequest period = params.filters().get("period");
        assertThat(period.min()).isEqualTo("2026-03");
        assertThat(period.max()).isEqualTo("2026-03");

        TableColumnFilterRequest amount = params.filters().get("amount");
        assertThat(amount.minExcl()).isTrue();
        assertThat(amount.maxExcl()).isFalse();

        assertErrorCode("TF-1005", () -> TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), "{\"period\":{\"dateMode\":\"range\",\"min\":\"2026-13-01\"}}", null, null));
    }

    @Test
    @DisplayName("日期双分签互斥保留与数值/字典多选解析正确")
    void parsesValidFiltersAndSort() {
        String json = """
                {
                  "status": {"values": ["1", "2", "__BLANK__"]},
                  "hireDate": {"dateMode": "month", "values": ["2026-03", "__BLANK__"], "min": "2026-01-01"},
                  "amount": {"min": "100.50", "max": "500"}
                }
                """;
        TableFilterParams params = TableFilterParser.parseAndValidate(
                REGISTRY, Set.of(), json, "amount", "desc");
        assertThat(params.hasSort()).isTrue();
        assertThat(params.sortKey()).isEqualTo("amount");
        assertThat(params.sortDir()).isEqualTo("desc");

        TableColumnFilterRequest hireFilter = params.filters().get("hireDate");
        assertThat(hireFilter.dateMode()).isEqualTo("month");
        assertThat(hireFilter.values()).containsExactly("2026-03", "__BLANK__");
        assertThat(hireFilter.min()).isNull();
        assertThat(TableFilterParser.clampLimit(null)).isEqualTo(200);
        assertThat(TableFilterParser.clampLimit(999)).isEqualTo(200);
        assertThat(TableFilterParser.clampLimit(50)).isEqualTo(50);
    }

    private static void assertErrorCode(String expectedCode, Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode().code())
                .isEqualTo(expectedCode);
    }
}
