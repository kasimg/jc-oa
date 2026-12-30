package com.jc.oa.common.web.tablefilter;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry.ColumnDef;
import com.jc.oa.common.web.tablefilter.dto.TableFacetOptionView;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 列表表头筛选、排序与交叉分面统一执行闸:
 * 串起 ReadGate 字段 ACL 隐藏列判定、白名单校验与 NamedParameterJdbcTemplate 参数化执行。
 */
@Component
@RequiredArgsConstructor
public class TableFilterGate {

    private static final String PARAM_LIMIT = "tf_page_limit";
    private static final String PARAM_OFFSET = "tf_page_offset";

    private final ReadGate readGate;
    private final RoleViewSource roles;
    private final NamedParameterJdbcTemplate jdbc;

    /** 当前身份在 readKey 下的隐藏字段集 (fail-closed 拦截筛选/排序/分面)。 */
    public Set<String> hiddenColumns(String readKey) {
        return readGate.hiddenColumnSet(readKey, roles.current());
    }

    /** 校验并解析 colFilters + sortKey + sortDir (同时校验字段 ACL)。 */
    public TableFilterParams parseAndValidate(String readKey, TableFilterRegistry registry,
            String colFiltersJson, String sortKey, String sortDir) {
        return TableFilterParser.parseAndValidate(
                registry, hiddenColumns(readKey), colFiltersJson, sortKey, sortDir);
    }

    /** 校验分面列 (同时校验字段 ACL)。 */
    public ColumnDef validateFacetCol(String readKey, TableFilterRegistry registry, String facetCol) {
        return TableFilterParser.validateFacetCol(registry, hiddenColumns(readKey), facetCol);
    }

    /** 分页查询主键 id 列表 (与分面/导出共享同一基础表与行级范围谓词)。 */
    public PageView<Long> queryPagedIds(TableFilterRegistry registry, TableFilterParams parsed,
            String idExpr, String fromAndJoinsSql, List<String> basePredicates,
            Map<String, Object> baseParams, String defaultOrderBy, long page, long size) {
        Page<Long> paging = PageSupport.of(page, size);
        Map<String, Object> sqlParams = new LinkedHashMap<>(baseParams);
        String whereClause = buildWhereClause(registry, parsed, null, basePredicates, sqlParams);
        Long totalCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + fromAndJoinsSql + " WHERE " + whereClause,
                sqlParams, Long.class);
        long total = totalCount == null ? 0L : totalCount;
        if (total == 0L) {
            return PageView.of(0L, paging.getCurrent(), paging.getSize(), List.of());
        }
        String orderBy = TableFilterSqlSupport.buildOrderBy(registry, parsed, defaultOrderBy);
        sqlParams.put(PARAM_LIMIT, paging.getSize());
        sqlParams.put(PARAM_OFFSET, paging.offset());
        List<Long> ids = jdbc.queryForList("SELECT " + idExpr + " FROM " + fromAndJoinsSql
                        + " WHERE " + whereClause + " ORDER BY " + orderBy
                        + " LIMIT :" + PARAM_LIMIT + " OFFSET :" + PARAM_OFFSET,
                sqlParams, Long.class);
        return PageView.of(total, paging.getCurrent(), paging.getSize(), ids);
    }

    /** 全量查询满足条件的主键 id 列表 (供导出与主列表同口径对齐)。 */
    public List<Long> queryAllIds(TableFilterRegistry registry, TableFilterParams parsed,
            String idExpr, String fromAndJoinsSql, List<String> basePredicates,
            Map<String, Object> baseParams, String defaultOrderBy) {
        Map<String, Object> sqlParams = new LinkedHashMap<>(baseParams);
        String whereClause = buildWhereClause(registry, parsed, null, basePredicates, sqlParams);
        String orderBy = TableFilterSqlSupport.buildOrderBy(registry, parsed, defaultOrderBy);
        return jdbc.queryForList("SELECT " + idExpr + " FROM " + fromAndJoinsSql
                + " WHERE " + whereClause + " ORDER BY " + orderBy, sqlParams, Long.class);
    }

    /** 交叉分面聚合: 自动跳过 facetCol 自身筛选, 保留其余列条件与基础/行级范围谓词。 */
    public TableFacetResult queryFacets(String readKey, TableFilterRegistry registry,
            TableFilterParams parsed, String facetCol, String facetKw, Integer limit,
            String fromAndJoinsSql, List<String> basePredicates, Map<String, Object> baseParams) {
        ColumnDef col = validateFacetCol(readKey, registry, facetCol);
        int clampedLimit = TableFilterParser.clampLimit(limit);
        Map<String, Object> sqlParams = new LinkedHashMap<>(baseParams);
        List<String> predicates = new ArrayList<>(basePredicates);
        predicates.addAll(TableFilterSqlSupport.buildFilterPredicates(
                registry, parsed.filters(), col.key(), sqlParams));
        String sql = TableFilterSqlSupport.buildFacetSql(
                col, fromAndJoinsSql, predicates, facetKw, clampedLimit, sqlParams);
        int[] totalHolder = {0};
        List<TableFacetOptionView> items = jdbc.query(sql, sqlParams, (rs, rowNum) -> {
            String value = rs.getString(TableFilterConstants.COL_FACET_VAL);
            int count = rs.getInt(TableFilterConstants.COL_FACET_CNT);
            totalHolder[0] = rs.getInt(TableFilterConstants.COL_TOTAL_DISTINCT);
            return new TableFacetOptionView(value, resolveLabel(col, value), count);
        });
        return new TableFacetResult(items, totalHolder[0], totalHolder[0] > items.size());
    }

    private static String buildWhereClause(TableFilterRegistry registry, TableFilterParams parsed,
            String excludedColKey, List<String> basePredicates, Map<String, Object> sqlParams) {
        List<String> predicates = new ArrayList<>(basePredicates);
        predicates.addAll(TableFilterSqlSupport.buildFilterPredicates(
                registry, parsed.filters(), excludedColKey, sqlParams));
        return predicates.isEmpty() ? "1 = 1" : String.join(" AND ", predicates);
    }

    private static String resolveLabel(ColumnDef col, String value) {
        if (TableFilterConstants.BLANK_VALUE.equals(value)) {
            return TableFilterConstants.BLANK_LABEL;
        }
        if (col.labelResolver() == null) {
            return value;
        }
        String resolved = col.labelResolver().apply(value);
        return OaTexts.hasText(resolved) ? resolved : value;
    }
}
