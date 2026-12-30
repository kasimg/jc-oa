package com.jc.oa.common.web.tablefilter;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 声明式表头筛选/排序/分面列白名单注册表 (服务端唯一列映射源, 杜绝前端入参拼 SQL)。
 */
public final class TableFilterRegistry {

    /**
     * 单个白名单列定义。
     *
     * @param key                 前端列键
     * @param kind                列数据类型
     * @param filterExpr          筛选 SQL 表达式 (纯服务端静态字面量)
     * @param sortExpr            排序 SQL 表达式 (纯服务端静态字面量)
     * @param facetExpr           可选分面 SQL 表达式覆盖 (null 时由 kind + filterExpr 派生)
     * @param aclFields           受字段 ACL 管控的 DTO 字段名集 (任一隐藏即禁筛禁排禁分面)
     * @param labelResolver       可选枚举/维表展示文案映射 (输入 raw string, 输出 label)
     * @param keywordValueResolver 可选枚举/维表关键词反查器 (输入 keyword, 输出匹配 raw 值集)
     */
    public record ColumnDef(
            String key,
            TableColumnKindEnum kind,
            String filterExpr,
            String sortExpr,
            String facetExpr,
            Set<String> aclFields,
            Function<String, String> labelResolver,
            Function<String, List<String>> keywordValueResolver) {
    }

    private final Map<String, ColumnDef> columns;

    private TableFilterRegistry(Map<String, ColumnDef> columns) {
        this.columns = Collections.unmodifiableMap(columns);
    }

    public static Builder builder() {
        return new Builder();
    }

    public ColumnDef get(String colKey) {
        return colKey == null ? null : columns.get(colKey);
    }

    public boolean contains(String colKey) {
        return colKey != null && columns.containsKey(colKey);
    }

    public Set<String> keys() {
        return columns.keySet();
    }

    /** 检查列键或其关联的任一 DTO 字段是否在当前身份隐藏列清单内。 */
    public boolean isHidden(ColumnDef col, Set<String> hiddenColumns) {
        if (col == null || hiddenColumns == null || hiddenColumns.isEmpty()) {
            return false;
        }
        if (hiddenColumns.contains(col.key())) {
            return true;
        }
        for (String field : col.aclFields()) {
            if (hiddenColumns.contains(field)) {
                return true;
            }
        }
        return false;
    }

    /** 流式构造器。 */
    public static final class Builder {

        private final Map<String, ColumnDef> columns = new LinkedHashMap<>();

        private Builder() {
        }

        public Builder textCol(String key, String expr) {
            return textCol(key, expr, Set.of(key));
        }

        public Builder textCol(String key, String expr, Set<String> aclFields) {
            String sortExpr = "NULLIF(BTRIM(CAST(" + expr + " AS TEXT)), '')";
            return column(new ColumnDef(key, TableColumnKindEnum.TEXT, expr, sortExpr, null,
                    normalizeAcl(key, aclFields), null, null));
        }

        public Builder intDictCol(String key, String expr, Function<String, String> labelResolver,
                Function<String, List<String>> keywordValueResolver, Set<String> aclFields) {
            return column(new ColumnDef(key, TableColumnKindEnum.INT_DICT, expr, expr, null,
                    normalizeAcl(key, aclFields), labelResolver, keywordValueResolver));
        }

        public Builder longDictCol(String key, String filterExpr, String sortExpr,
                Function<String, String> labelResolver,
                Function<String, List<String>> keywordValueResolver, Set<String> aclFields) {
            String effectiveSort = sortExpr == null ? filterExpr : sortExpr;
            return column(new ColumnDef(key, TableColumnKindEnum.LONG_DICT, filterExpr, effectiveSort,
                    null, normalizeAcl(key, aclFields), labelResolver, keywordValueResolver));
        }

        public Builder stringDictCol(String key, String filterExpr, String sortExpr,
                Function<String, String> labelResolver,
                Function<String, List<String>> keywordValueResolver, Set<String> aclFields) {
            String effectiveSort = sortExpr == null ? filterExpr : sortExpr;
            return column(new ColumnDef(key, TableColumnKindEnum.STRING_DICT, filterExpr, effectiveSort,
                    null, normalizeAcl(key, aclFields), labelResolver, keywordValueResolver));
        }

        public Builder dateCol(String key, String expr) {
            return dateCol(key, expr, Set.of(key));
        }

        public Builder dateCol(String key, String expr, Set<String> aclFields) {
            return column(new ColumnDef(key, TableColumnKindEnum.DATE, expr, expr, null,
                    normalizeAcl(key, aclFields), null, null));
        }

        public Builder monthCol(String key, String expr) {
            return monthCol(key, expr, Set.of(key));
        }

        public Builder monthCol(String key, String expr, Set<String> aclFields) {
            String sortExpr = "NULLIF(BTRIM(CAST(" + expr + " AS TEXT)), '')";
            return column(new ColumnDef(key, TableColumnKindEnum.MONTH, expr, sortExpr, null,
                    normalizeAcl(key, aclFields), null, null));
        }

        public Builder numberCol(String key, String expr) {
            return numberCol(key, expr, Set.of(key));
        }

        public Builder numberCol(String key, String expr, Set<String> aclFields) {
            return column(new ColumnDef(key, TableColumnKindEnum.NUMBER, expr, expr, null,
                    normalizeAcl(key, aclFields), null, null));
        }

        public Builder multiCol(String key, String expr) {
            return multiCol(key, expr, Set.of(key));
        }

        public Builder multiCol(String key, String expr, Set<String> aclFields) {
            String sortExpr = "NULLIF(BTRIM(CAST(" + expr + " AS TEXT)), '')";
            return column(new ColumnDef(key, TableColumnKindEnum.MULTI, expr, sortExpr, null,
                    normalizeAcl(key, aclFields), null, null));
        }

        public Builder column(ColumnDef col) {
            columns.put(col.key(), col);
            return this;
        }

        public TableFilterRegistry build() {
            return new TableFilterRegistry(columns);
        }

        private static Set<String> normalizeAcl(String key, Set<String> aclFields) {
            return (aclFields == null || aclFields.isEmpty()) ? Set.of(key) : Set.copyOf(aclFields);
        }
    }
}
