package com.jc.oa.common.web.tablefilter;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry.ColumnDef;
import com.jc.oa.common.web.tablefilter.dto.TableColumnFilterRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 表头筛选、排序与交叉分面 SQL 构造器:
 * 全部表达式源自服务端白名单 {@link TableFilterRegistry}, 全部值走命名参数绑定 (零 ${})。
 */
public final class TableFilterSqlSupport {

    private TableFilterSqlSupport() {
    }

    /** 构建 WHERE 谓词列表 (可选跳过 excludedColKey 用于交叉分面聚合)。 */
    public static List<String> buildFilterPredicates(TableFilterRegistry registry,
            Map<String, TableColumnFilterRequest> filters, String excludedColKey,
            Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        if (filters == null || filters.isEmpty()) {
            return predicates;
        }
        for (Map.Entry<String, TableColumnFilterRequest> entry : filters.entrySet()) {
            if (entry.getKey().equals(excludedColKey)) {
                continue;
            }
            ColumnDef col = registry.get(entry.getKey());
            if (col != null) {
                appendColumnPredicate(col, entry.getValue(), predicates, params);
            }
        }
        return predicates;
    }

    /** 构造安全 ORDER BY 子句 (空排序态回落 defaultOrderBy; 排序列空值统一压后)。 */
    public static String buildOrderBy(TableFilterRegistry registry, TableFilterParams params,
            String defaultOrderBy) {
        if (params == null || !params.hasSort()) {
            return defaultOrderBy;
        }
        ColumnDef col = registry.get(params.sortKey());
        if (col == null) {
            return defaultOrderBy;
        }
        String dir = TableFilterConstants.SORT_ASC.equals(params.sortDir())
                ? TableFilterConstants.SQL_ASC : TableFilterConstants.SQL_DESC;
        return col.sortExpr() + " " + dir + " NULLS LAST, " + defaultOrderBy;
    }

    /** 构造列交叉分面 SQL (含 COUNT(*) OVER() 总唯一值数与 LIMIT 截断)。 */
    public static String buildFacetSql(ColumnDef col, String fromAndJoinsSql,
            List<String> wherePredicates, String facetKw, int limit, Map<String, Object> params) {
        params.put(TableFilterConstants.PARAM_FACET_LIMIT, limit);
        String innerWhere = wherePredicates.isEmpty()
                ? "1 = 1" : String.join(" AND ", wherePredicates);
        String innerSql = buildInnerFacetSql(col, fromAndJoinsSql, innerWhere);
        String kwPredicate = buildFacetKwPredicate(col, facetKw, params);
        String outerWhere = kwPredicate == null ? "" : " WHERE " + kwPredicate;
        String facetOrder = col.kind() == TableColumnKindEnum.DATE
                ? "g.facet_val DESC" : "g.facet_cnt DESC, g.facet_val ASC";
        return "SELECT g.facet_val, g.facet_cnt, COUNT(*) OVER() AS total_distinct FROM ("
                + innerSql + ") g" + outerWhere
                + " ORDER BY (g.facet_val = '" + TableFilterConstants.BLANK_VALUE + "') ASC, "
                + facetOrder + " LIMIT :" + TableFilterConstants.PARAM_FACET_LIMIT;
    }

    /** LIKE 通配符转义 (配合 ESCAPE '\')。 */
    public static String escapeLike(String raw) {
        return raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String buildInnerFacetSql(ColumnDef col, String fromAndJoinsSql,
            String innerWhere) {
        if (col.kind() == TableColumnKindEnum.MULTI) {
            String expr = col.filterExpr();
            return "SELECT _tf_u.facet_val, COUNT(*) AS facet_cnt FROM "
                    + fromAndJoinsSql
                    + " CROSS JOIN LATERAL (SELECT DISTINCT COALESCE(NULLIF(BTRIM(_tf_item), ''), '"
                    + TableFilterConstants.BLANK_VALUE + "') AS facet_val"
                    + " FROM regexp_split_to_table(CASE WHEN " + expr
                    + " IS NULL OR BTRIM(CAST(" + expr + " AS TEXT)) = '' THEN '' "
                    + "ELSE regexp_replace(CAST(" + expr + " AS TEXT), '^[\\s,，、]+|[\\s,，、]+$', '', 'g') END, "
                    + "'\\s*[,，、][\\s,，、]*') AS _tf_item) _tf_u"
                    + " WHERE " + innerWhere + " GROUP BY 1";
        }
        return "SELECT " + facetValueExpr(col) + " AS facet_val, COUNT(*) AS facet_cnt FROM "
                + fromAndJoinsSql + " WHERE " + innerWhere + " GROUP BY 1";
    }

    private static String facetValueExpr(ColumnDef col) {
        if (OaTexts.hasText(col.facetExpr())) {
            return col.facetExpr();
        }
        String expr = col.filterExpr();
        return switch (col.kind()) {
            case DATE -> "COALESCE(to_char(" + expr + ", 'YYYY-MM'), '"
                    + TableFilterConstants.BLANK_VALUE + "')";
            case INT_DICT, LONG_DICT, NUMBER -> "COALESCE(CAST(" + expr + " AS TEXT), '"
                    + TableFilterConstants.BLANK_VALUE + "')";
            default -> "COALESCE(NULLIF(BTRIM(CAST(" + expr + " AS TEXT)), ''), '"
                    + TableFilterConstants.BLANK_VALUE + "')";
        };
    }

    private static String buildFacetKwPredicate(ColumnDef col, String facetKw,
            Map<String, Object> params) {
        if (!OaTexts.hasText(facetKw)) {
            return null;
        }
        String trimmed = OaTexts.trim(facetKw);
        boolean includeBlank = TableFilterConstants.BLANK_LABEL.toLowerCase(Locale.ROOT)
                .contains(trimmed.toLowerCase(Locale.ROOT));
        if (col.keywordValueResolver() != null) {
            return buildDictKwPredicate(col.keywordValueResolver().apply(trimmed), includeBlank, params);
        }
        params.put(TableFilterConstants.PARAM_FACET_KW,
                "%" + escapeLike(trimmed.toLowerCase(Locale.ROOT)) + "%");
        if (includeBlank) {
            return "(g.facet_val = '" + TableFilterConstants.BLANK_VALUE
                    + "' OR LOWER(g.facet_val) LIKE :" + TableFilterConstants.PARAM_FACET_KW
                    + " ESCAPE '\\')";
        }
        return "(g.facet_val <> '" + TableFilterConstants.BLANK_VALUE
                + "' AND LOWER(g.facet_val) LIKE :" + TableFilterConstants.PARAM_FACET_KW
                + " ESCAPE '\\')";
    }

    private static String buildDictKwPredicate(List<String> matched, boolean includeBlank,
            Map<String, Object> params) {
        if (matched == null || matched.isEmpty()) {
            return includeBlank ? "g.facet_val = '" + TableFilterConstants.BLANK_VALUE + "'"
                    : TableFilterConstants.FALSE_PREDICATE;
        }
        params.put(TableFilterConstants.PARAM_FACET_KW_VALS, matched);
        if (includeBlank) {
            return "(g.facet_val IN (:" + TableFilterConstants.PARAM_FACET_KW_VALS
                    + ") OR g.facet_val = '" + TableFilterConstants.BLANK_VALUE + "')";
        }
        return "g.facet_val IN (:" + TableFilterConstants.PARAM_FACET_KW_VALS + ")";
    }

    private static void appendColumnPredicate(ColumnDef col, TableColumnFilterRequest cond,
            List<String> predicates, Map<String, Object> params) {
        if (cond.values() != null && !cond.values().isEmpty()) {
            appendValuesPredicate(col, cond.values(), predicates, params);
        }
        if (OaTexts.hasText(cond.contains())) {
            appendContainsPredicate(col, OaTexts.trim(cond.contains()), predicates, params);
        }
        if (OaTexts.hasText(cond.min()) || OaTexts.hasText(cond.max())) {
            appendRangePredicate(col, cond, predicates, params);
        }
    }

    private static void appendValuesPredicate(ColumnDef col, List<String> values,
            List<String> predicates, Map<String, Object> params) {
        boolean hasBlank = values.contains(TableFilterConstants.BLANK_VALUE);
        List<String> nonBlank = values.stream()
                .filter(v -> !TableFilterConstants.BLANK_VALUE.equals(v)).toList();
        List<String> ors = new ArrayList<>();
        if (hasBlank) {
            ors.add(blankSql(col));
        }
        if (!nonBlank.isEmpty()) {
            appendNonBlankValues(col, nonBlank, ors, params);
        }
        if (!ors.isEmpty()) {
            predicates.add("(" + String.join(" OR ", ors) + ")");
        }
    }

    private static void appendNonBlankValues(ColumnDef col, List<String> nonBlank,
            List<String> ors, Map<String, Object> params) {
        String expr = col.filterExpr();
        if (col.kind() == TableColumnKindEnum.DATE) {
            List<String> months = nonBlank.stream()
                    .filter(v -> TableFilterConstants.MONTH_PATTERN.matcher(v).matches()).toList();
            List<LocalDate> dates = nonBlank.stream()
                    .filter(v -> !TableFilterConstants.MONTH_PATTERN.matcher(v).matches())
                    .map(OaTime::parseDate).toList();
            if (!months.isEmpty()) {
                ors.add("to_char(" + expr + ", 'YYYY-MM') IN (:" + bind(params, months) + ")");
            }
            if (!dates.isEmpty()) {
                ors.add("CAST(" + expr + " AS DATE) IN (:" + bind(params, dates) + ")");
            }
            return;
        }
        if (col.kind() == TableColumnKindEnum.MULTI) {
            ors.add("EXISTS (SELECT 1 FROM regexp_split_to_table(CAST(" + expr
                    + " AS TEXT), '[,，、]') AS _tf_u WHERE BTRIM(_tf_u) IN (:" + bind(params, nonBlank) + "))");
            return;
        }
        String colRef = isStringCol(col.kind()) ? "BTRIM(CAST(" + expr + " AS TEXT))" : expr;
        ors.add(colRef + " IN (:" + bind(params, convertList(col.kind(), nonBlank)) + ")");
    }

    private static void appendContainsPredicate(ColumnDef col, String kw,
            List<String> predicates, Map<String, Object> params) {
        if (col.keywordValueResolver() != null) {
            List<String> matched = col.keywordValueResolver().apply(kw);
            if (matched == null || matched.isEmpty()) {
                predicates.add(TableFilterConstants.FALSE_PREDICATE);
                return;
            }
            predicates.add(col.filterExpr() + " IN (:"
                    + bind(params, convertList(col.kind(), matched)) + ")");
            return;
        }
        String pattern = "%" + escapeLike(kw.toLowerCase(Locale.ROOT)) + "%";
        String target = col.kind() == TableColumnKindEnum.DATE
                ? "to_char(" + col.filterExpr() + ", 'YYYY-MM-DD')"
                : "LOWER(CAST(" + col.filterExpr() + " AS TEXT))";
        predicates.add(target + " LIKE :" + bind(params, pattern) + " ESCAPE '\\'");
    }

    private static void appendRangePredicate(ColumnDef col, TableColumnFilterRequest cond,
            List<String> predicates, Map<String, Object> params) {
        String target = rangeTargetExpr(col);
        if (OaTexts.hasText(cond.min())) {
            String op = Boolean.TRUE.equals(cond.minExcl()) ? " > :" : " >= :";
            predicates.add(target + op + bind(params, convertBound(col.kind(), cond.min())));
        }
        if (OaTexts.hasText(cond.max())) {
            String op = Boolean.TRUE.equals(cond.maxExcl()) ? " < :" : " <= :";
            predicates.add(target + op + bind(params, convertBound(col.kind(), cond.max())));
        }
    }

    private static String rangeTargetExpr(ColumnDef col) {
        if (col.kind() == TableColumnKindEnum.DATE) {
            return "CAST(" + col.filterExpr() + " AS DATE)";
        }
        if (isStringCol(col.kind())) {
            return "BTRIM(CAST(" + col.filterExpr() + " AS TEXT))";
        }
        return col.filterExpr();
    }

    private static String blankSql(ColumnDef col) {
        String expr = col.filterExpr();
        if (isStringCol(col.kind()) || col.kind() == TableColumnKindEnum.MULTI) {
            return "(" + expr + " IS NULL OR BTRIM(CAST(" + expr + " AS TEXT)) = '')";
        }
        return expr + " IS NULL";
    }

    private static boolean isStringCol(TableColumnKindEnum kind) {
        return kind == TableColumnKindEnum.TEXT
                || kind == TableColumnKindEnum.MONTH
                || kind == TableColumnKindEnum.STRING_DICT;
    }

    private static Object convertList(TableColumnKindEnum kind, List<String> vals) {
        return switch (kind) {
            case INT_DICT -> vals.stream().map(Integer::valueOf).toList();
            case LONG_DICT -> vals.stream().map(Long::valueOf).toList();
            case NUMBER -> vals.stream().map(BigDecimal::new).toList();
            default -> vals;
        };
    }

    private static Object convertBound(TableColumnKindEnum kind, String val) {
        return switch (kind) {
            case DATE -> OaTime.parseDate(val);
            case NUMBER -> new BigDecimal(val);
            case INT_DICT -> Integer.valueOf(val);
            case LONG_DICT -> Long.valueOf(val);
            default -> val;
        };
    }

    private static String bind(Map<String, Object> params, Object value) {
        String name = TableFilterConstants.PARAM_PREFIX + params.size();
        params.put(name, value);
        return name;
    }
}
