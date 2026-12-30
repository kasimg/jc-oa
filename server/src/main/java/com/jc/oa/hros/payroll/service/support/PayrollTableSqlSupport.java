package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 薪酬表头筛选公共 SQL 谓词与枚举词面映射助手 (区隔离 + 组织范围 + 兼容旧参数)。
 */
public final class PayrollTableSqlSupport {

    public static final String PARAM_ZONE = "base_zone";
    public static final String PARAM_BASE_ID = "base_base_id";
    public static final String PARAM_VISIBLE = "base_visible_emp_ids";

    private static final String SQL_BASE_ID_IS_NULL = ".base_id IS NULL";
    private static final String SQL_BASE_ID_EQ = ".base_id = :" + PARAM_BASE_ID;
    private static final String SQL_ZONE_EQ = ".zone = :" + PARAM_ZONE;

    private PayrollTableSqlSupport() {
    }

    /** 构造带 (zone, base_id) 隔离的基础参数表与谓词列表。 */
    public static List<String> baseZonePredicates(String alias, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add(alias + ".deleted = false");
        appendZoneOnly(alias, predicates, params);
        return predicates;
    }

    /** 仅追加 (zone, base_id) 条件 (用于不含 deleted 列的子查询或自组装表)。 */
    public static void appendZoneOnly(String alias, List<String> predicates,
            Map<String, Object> params) {
        if (!PayrollZoneSqlSupport.scoped()) {
            return;
        }
        predicates.add(alias + SQL_ZONE_EQ);
        params.put(PARAM_ZONE, PayrollZoneSqlSupport.filterZone());
        if (PayrollZoneHolder.isBase()) {
            predicates.add(alias + SQL_BASE_ID_EQ);
            params.put(PARAM_BASE_ID, PayrollZoneSqlSupport.filterBaseId());
        } else {
            predicates.add(alias + SQL_BASE_ID_IS_NULL);
        }
    }

    /** 返回供 JOIN/子查询使用的区条件 SQL 片段并写入参数。 */
    public static String zoneConditionSql(String alias, Map<String, Object> params) {
        if (!PayrollZoneSqlSupport.scoped()) {
            return "1 = 1";
        }
        params.put(PARAM_ZONE, PayrollZoneSqlSupport.filterZone());
        if (PayrollZoneHolder.isBase()) {
            params.put(PARAM_BASE_ID, PayrollZoneSqlSupport.filterBaseId());
            return alias + SQL_ZONE_EQ + " AND " + alias + SQL_BASE_ID_EQ;
        }
        return alias + SQL_ZONE_EQ + " AND " + alias + SQL_BASE_ID_IS_NULL;
    }

    /** 追加组织数据范围员工集谓词 (null = 不限; 空集由调用方提前短路)。 */
    public static void appendVisibleEmployees(String colExpr, Set<Long> visible,
            List<String> predicates, Map<String, Object> params) {
        if (visible != null && !visible.isEmpty()) {
            predicates.add(colExpr + " IN (:" + PARAM_VISIBLE + ")");
            params.put(PARAM_VISIBLE, new ArrayList<>(visible));
        }
    }

    /** 追加大小写不敏感 LIKE 谓词。 */
    public static void appendLike(String expr, String raw, String paramName,
            List<String> predicates, Map<String, Object> params) {
        String trimmed = OaTexts.trim(raw);
        if (!OaTexts.hasText(trimmed)) {
            return;
        }
        params.put(paramName, "%" + TableFilterSqlSupport.escapeLike(trimmed.toLowerCase(Locale.ROOT)) + "%");
        predicates.add("LOWER(COALESCE(" + expr + ", '')) LIKE :" + paramName + " ESCAPE '\\'");
    }

    /** 追加等值谓词 (value 非空时生效)。 */
    public static void appendEq(String expr, Object value, String paramName,
            List<String> predicates, Map<String, Object> params) {
        if (value != null) {
            predicates.add(expr + " = :" + paramName);
            params.put(paramName, value);
        }
    }

    /** 安全解析整数查询参数 (越界/非法折 null)。 */
    public static Integer intOrNull(String raw) {
        Long parsed = OrgIdUtils.parseOrNull(raw);
        if (parsed == null || parsed < Integer.MIN_VALUE || parsed > Integer.MAX_VALUE) {
            return null;
        }
        return parsed.intValue();
    }

    /** 布尔映射关键词匹配。 */
    public static List<String> matchBooleanKeys(String kw, String trueLabel, String falseLabel) {
        String lower = OaTexts.trim(kw).toLowerCase(Locale.ROOT);
        List<String> matched = new ArrayList<>();
        if (trueLabel.toLowerCase(Locale.ROOT).contains(lower)) {
            matched.add("true");
        }
        if (falseLabel.toLowerCase(Locale.ROOT).contains(lower)) {
            matched.add("false");
        }
        return matched;
    }
}
