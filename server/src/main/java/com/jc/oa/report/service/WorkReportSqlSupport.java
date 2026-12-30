package com.jc.oa.report.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 工作汇报部门/全员分页查询 SQL 谓词装配 (与分面共用同一基础表与行级部门范围谓词)。
 */
public final class WorkReportSqlSupport {

    public static final String FROM_SQL = "work_report wr"
            + " LEFT JOIN hros_employee e ON e.sys_user_id = wr.reporter_user_id AND e.deleted = false"
            + " LEFT JOIN hros_department d ON d.id = e.department_id AND d.deleted = false";

    public static final String DEFAULT_ORDER_BY = "wr.period_date DESC, wr.id DESC";

    private WorkReportSqlSupport() {
    }

    /** 构造工作汇报顶栏筛选与部门可见范围过滤谓词。 */
    public static List<String> buildBasePredicates(Set<Long> filterUserIds,
            WorkReportAdminValidator.DateRange range, String keyword, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("wr.deleted = false");
        if (filterUserIds != null) {
            predicates.add("wr.reporter_user_id IN (:base_user_ids)");
            params.put("base_user_ids", new ArrayList<>(filterUserIds));
        }
        if (range.start() != null) {
            predicates.add("wr.period_date >= :base_start_date");
            params.put("base_start_date", range.start());
        }
        if (range.end() != null) {
            predicates.add("wr.period_date <= :base_end_date");
            params.put("base_end_date", range.end());
        }
        appendKeyword(keyword, predicates, params);
        return predicates;
    }

    private static void appendKeyword(String keyword, List<String> predicates,
            Map<String, Object> params) {
        String trimmed = OaTexts.trim(keyword);
        if (!OaTexts.hasText(trimmed)) {
            return;
        }
        params.put("base_kw",
                "%" + TableFilterSqlSupport.escapeLike(trimmed.toLowerCase(Locale.ROOT)) + "%");
        predicates.add("(LOWER(COALESCE(wr.reporter_name, '')) LIKE :base_kw ESCAPE '\\'"
                + " OR LOWER(COALESCE(wr.content->>'today', '')) LIKE :base_kw ESCAPE '\\'"
                + " OR LOWER(COALESCE(wr.content->>'plan', '')) LIKE :base_kw ESCAPE '\\')");
    }
}
