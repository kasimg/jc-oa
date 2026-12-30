package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.dto.PersonnelRosterFilterRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 花名册基础查询 SQL 谓词装配 (与分面/导出共用同一基础表与行级作用域谓词)。
 */
public final class PersonnelRosterSqlSupport {

    public static final String FROM_SQL = "hros_employee e"
            + " LEFT JOIN hros_department d ON d.id = e.department_id AND d.deleted = false"
            + " LEFT JOIN hros_position p ON p.id = e.position_id AND p.deleted = false";

    public static final String DEFAULT_ORDER_BY = "e.id DESC";

    private static final String DEFAULT_TYPE_SQL = "e.work_status in (1, 2, 3)";
    private static final Map<Integer, String> TYPE_SQL = Map.ofEntries(
            Map.entry(PersonnelFieldConstants.TYPE_WAIT_ENTRY, "e.work_status = -1"),
            Map.entry(PersonnelFieldConstants.TYPE_PROBATION, "e.work_status = 1"),
            Map.entry(PersonnelFieldConstants.TYPE_ON_DUTY, "e.work_status in (1, 2)"),
            Map.entry(PersonnelFieldConstants.TYPE_PRE_LEAVE, "e.work_status = 3"),
            Map.entry(PersonnelFieldConstants.TYPE_LEFT, "e.work_status = 4"),
            Map.entry(PersonnelFieldConstants.TYPE_FORMAL, "e.work_status = 2"),
            Map.entry(PersonnelFieldConstants.TYPE_SOON_FORMAL,
                    "e.work_status = 1 and e.hire_date is not null and e.probation_months > 0"
                            + " and e.hire_date + (e.probation_months * interval '1 month')"
                            + " between current_date and current_date + interval '30 days'"),
            Map.entry(PersonnelFieldConstants.TYPE_ABNORMAL, "e.is_incorrect = true"),
            Map.entry(PersonnelFieldConstants.TYPE_FULL_TIME, "e.work_type = 0"));

    private PersonnelRosterSqlSupport() {
    }

    /** 构造花名册顶栏/既有筛选与范围过滤谓词。 */
    public static List<String> buildBasePredicates(PersonnelRosterFilterRequest filter,
            List<Long> scopeIds, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("e.deleted = false");
        predicates.add(typeSql(filter.type()));
        appendKeyword(filter.keyword(), predicates, params);
        appendExactFilters(filter, predicates, params);
        if (scopeIds != null) {
            predicates.add("e.id IN (:base_scope_ids)");
            params.put("base_scope_ids", scopeIds);
        }
        return predicates;
    }

    private static String typeSql(Integer type) {
        return type == null ? DEFAULT_TYPE_SQL : TYPE_SQL.getOrDefault(type, DEFAULT_TYPE_SQL);
    }

    private static void appendKeyword(String keyword, List<String> predicates,
            Map<String, Object> params) {
        String trimmed = OaTexts.trim(keyword);
        if (!OaTexts.hasText(trimmed)) {
            return;
        }
        params.put("base_kw", "%" + TableFilterSqlSupport.escapeLike(trimmed.toLowerCase(Locale.ROOT)) + "%");
        predicates.add("(LOWER(COALESCE(e.emp_name, '')) LIKE :base_kw ESCAPE '\\'"
                + " OR LOWER(COALESCE(e.emp_no, '')) LIKE :base_kw ESCAPE '\\'"
                + " OR LOWER(COALESCE(e.mobile, '')) LIKE :base_kw ESCAPE '\\')");
    }

    private static void appendExactFilters(PersonnelRosterFilterRequest filter,
            List<String> predicates, Map<String, Object> params) {
        addEq(predicates, params, "e.department_id", "base_dept_id", filter.departmentId());
        addEq(predicates, params, "e.position_id", "base_pos_id", filter.positionId());
        addIn(predicates, params, "e.work_type", "base_work_types", filter.workTypes());
        addIn(predicates, params, "e.work_status", "base_work_statuses", filter.workStatuses());
        addEq(predicates, params, "e.sex", "base_sex", filter.sex());
        addEq(predicates, params, "e.job_level_id", "base_job_level_id", filter.jobLevelId());
        if (filter.hireFrom() != null) {
            predicates.add("e.hire_date >= :base_hire_from");
            params.put("base_hire_from", filter.hireFrom());
        }
        if (filter.hireTo() != null) {
            predicates.add("e.hire_date <= :base_hire_to");
            params.put("base_hire_to", filter.hireTo());
        }
    }

    private static void addEq(List<String> predicates, Map<String, Object> params,
            String col, String param, Object value) {
        if (value != null) {
            predicates.add(col + " = :" + param);
            params.put(param, value);
        }
    }

    private static void addIn(List<String> predicates, Map<String, Object> params,
            String col, String param, List<?> values) {
        if (values != null && !values.isEmpty()) {
            predicates.add(col + " IN (:" + param + ")");
            params.put(param, values);
        }
    }
}
