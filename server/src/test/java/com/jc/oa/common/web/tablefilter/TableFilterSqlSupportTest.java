package com.jc.oa.common.web.tablefilter;

import com.jc.oa.common.web.tablefilter.dto.TableColumnFilterRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 公共 SQL 拼装与交叉分面构造纯单测:
 * 验证零 ${}、命名参数化绑定、交叉分面排除自身列、LIKE 转义、NULLS LAST 排序与词典关键词匹配。
 */
class TableFilterSqlSupportTest {

    private static final TableFilterRegistry REGISTRY = TableFilterRegistry.builder()
            .textCol("empName", "e.emp_name")
            .intDictCol("status", "e.work_status",
                    v -> "1".equals(v) ? "试用" : v,
                    kw -> "试用".contains(kw) ? List.of("1") : List.of(),
                    Set.of("workStatus"))
            .dateCol("hireDate", "e.hire_date")
            .monthCol("period", "e.period_month")
            .numberCol("amount", "e.amount")
            .multiCol("tags", "e.tags", Set.of("tags"))
            .build();

    @Test
    @DisplayName("交叉分面跳过目标列自身筛选并保留其余列条件与参数绑定")
    void buildsCrossFacetPredicatesExcludingTargetCol() {
        String json = """
                {
                  "empName": {"contains": "100%_a\\\\b"},
                  "status": {"values": ["1", "__BLANK__"]},
                  "hireDate": {"dateMode": "range", "min": "2026-01-01", "max": "2026-03-31"},
                  "amount": {"min": "10.5"}
                }
                """;
        TableFilterParams params = TableFilterParser.parseAndValidate(REGISTRY, Set.of(), json, "hireDate", "asc");
        Map<String, Object> sqlParams = new LinkedHashMap<>();
        List<String> predicates = TableFilterSqlSupport.buildFilterPredicates(
                REGISTRY, params.filters(), "status", sqlParams);

        String joined = String.join(" AND ", predicates);
        assertThat(joined).doesNotContain("e.work_status").doesNotContain("${");
        assertThat(joined).contains("e.emp_name").contains("e.hire_date").contains("e.amount");
        assertThat(sqlParams.values()).contains("%100\\%\\_a\\\\b%",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31), new BigDecimal("10.5"));
    }

    @Test
    @DisplayName("按月分签、词典 contains 与 NULLS LAST 三态排序生成合法参数化 SQL")
    void buildsMonthFilterDictContainsAndNullsLastSort() {
        Map<String, TableColumnFilterRequest> filters = Map.of(
                "hireDate", new TableColumnFilterRequest(List.of("2026-03", "__BLANK__"), null, null, null, "month"),
                "status", new TableColumnFilterRequest(null, "试用", null, null, null));
        Map<String, Object> sqlParams = new LinkedHashMap<>();
        List<String> predicates = TableFilterSqlSupport.buildFilterPredicates(REGISTRY, filters, null, sqlParams);
        String joined = String.join(" AND ", predicates);

        assertThat(joined).contains("e.hire_date IS NULL").contains("to_char(e.hire_date, 'YYYY-MM') IN");
        assertThat(joined).contains("e.work_status IN");
        assertThat(sqlParams.values()).anySatisfy(v -> assertThat(v).isEqualTo(List.of("2026-03")));
        assertThat(sqlParams.values()).anySatisfy(v -> assertThat(v).isEqualTo(List.of(1)));

        TableFilterParams sortAsc = new TableFilterParams(Map.of(), "empName", "asc");
        assertThat(TableFilterSqlSupport.buildOrderBy(REGISTRY, sortAsc, "e.id DESC"))
                .isEqualTo("NULLIF(BTRIM(CAST(e.emp_name AS TEXT)), '') ASC NULLS LAST, e.id DESC");
        assertThat(TableFilterSqlSupport.buildOrderBy(REGISTRY, TableFilterParams.empty(), "e.id DESC"))
                .isEqualTo("e.id DESC");
    }

    @Test
    @DisplayName("分面 SQL 含 COUNT(*) OVER()、LIMIT 与空白关键字匹配")
    void buildsFacetSqlWithBlankKeywordAndLimit() {
        Map<String, Object> sqlParams = new LinkedHashMap<>();
        String sql = TableFilterSqlSupport.buildFacetSql(
                REGISTRY.get("hireDate"), "hros_employee e", List.of("e.deleted = false"),
                "空白", 200, sqlParams);
        assertThat(sql).contains("COUNT(*) OVER() AS total_distinct")
                .contains("to_char(e.hire_date, 'YYYY-MM')")
                .contains("LIMIT :tf_facet_limit")
                .doesNotContain("${");
        assertThat(sqlParams.get("tf_facet_limit")).isEqualTo(200);
        assertThat(sqlParams.get("tf_facet_kw")).isEqualTo("%空白%");
    }

    @Test
    @DisplayName("严格不等号 minExcl/maxExcl 发射 > / < 谓词")
    void buildsStrictInequalityPredicates() {
        String json = "{\"amount\":{\"min\":\"0\",\"minExcl\":true,\"max\":\"10\",\"maxExcl\":true}}";
        TableFilterParams parsed = TableFilterParser.parseAndValidate(REGISTRY, Set.of(), json, null, null);
        Map<String, Object> sqlParams = new LinkedHashMap<>();
        List<String> predicates = TableFilterSqlSupport.buildFilterPredicates(
                REGISTRY, parsed.filters(), null, sqlParams);
        String joined = String.join(" AND ", predicates);
        assertThat(joined).contains("e.amount > :").contains("e.amount < :");
        assertThat(joined).doesNotContain(">=").doesNotContain("<=");
    }

    @Test
    @DisplayName("MULTI 列支持中英文逗号与顿号拆分并按行去重")
    void buildsMultiSplitSqlWithChineseSeparatorsAndDistinct() {
        Map<String, Object> sqlParams = new LinkedHashMap<>();
        String facetSql = TableFilterSqlSupport.buildFacetSql(
                REGISTRY.get("tags"), "hros_employee e", List.of(), null, 200, sqlParams);
        assertThat(facetSql).contains("regexp_split_to_table").contains("[,，、]").contains("SELECT DISTINCT");

        Map<String, TableColumnFilterRequest> filters = Map.of(
                "tags", new TableColumnFilterRequest(List.of("标签A"), null, null, null, null));
        Map<String, Object> filterParams = new LinkedHashMap<>();
        List<String> predicates = TableFilterSqlSupport.buildFilterPredicates(
                REGISTRY, filters, null, filterParams);
        assertThat(String.join(" AND ", predicates))
                .contains("regexp_split_to_table").contains("[,，、]");
    }
}
