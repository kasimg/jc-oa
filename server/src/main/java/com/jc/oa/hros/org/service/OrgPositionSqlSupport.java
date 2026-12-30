package com.jc.oa.hros.org.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 岗位分页查询 SQL 谓词装配 (主列表与交叉分面共用同一基础表与筛选谓词)。
 */
public final class OrgPositionSqlSupport {

    public static final String FROM_SQL = "hros_position p"
            + " LEFT JOIN hros_job_category jc ON jc.id = p.job_title_group_id AND jc.deleted = false"
            + " LEFT JOIN hros_department d ON d.id = p.department_id AND d.deleted = false"
            + " LEFT JOIN hros_job_level ld ON ld.id = p.default_job_level_id AND ld.deleted = false"
            + " LEFT JOIN hros_job_level lt ON lt.id = p.job_level_top_id AND lt.deleted = false"
            + " LEFT JOIN hros_job_level lf ON lf.id = p.job_level_floor_id AND lf.deleted = false"
            + " LEFT JOIN ("
            + "     SELECT DISTINCT ON (m.post_id) m.post_id, r.name AS role_name"
            + "     FROM sys_post_role m"
            + "     JOIN sys_role r ON r.id = m.role_id AND r.deleted = false"
            + "     WHERE m.deleted = false"
            + "     ORDER BY m.post_id, m.id"
            + " ) pr ON pr.post_id = p.id"
            + " LEFT JOIN ("
            + "     SELECT e.position_id, COUNT(*)::int AS current_cnt"
            + "     FROM hros_employee e"
            + "     WHERE e.deleted = false AND e.work_status IN (1, 2) AND e.position_id IS NOT NULL"
            + "     GROUP BY e.position_id"
            + " ) hc ON hc.position_id = p.id";

    public static final String DEFAULT_ORDER_BY = "p.id DESC";

    private OrgPositionSqlSupport() {
    }

    /** 构造岗位列表顶栏/既有筛选谓词。 */
    public static List<String> buildBasePredicates(String keyword, Long categoryId,
            Long departmentId, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("p.deleted = false");
        String like = OaTexts.trim(keyword);
        if (OaTexts.hasText(like)) {
            params.put("base_kw",
                    "%" + TableFilterSqlSupport.escapeLike(like.toLowerCase(Locale.ROOT)) + "%");
            predicates.add("(LOWER(COALESCE(p.name, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(p.job_title_number, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(p.alias, '')) LIKE :base_kw ESCAPE '\\')");
        }
        if (categoryId != null) {
            predicates.add("p.job_title_group_id = :base_cat_id");
            params.put("base_cat_id", categoryId);
        }
        if (departmentId != null) {
            predicates.add("p.department_id = :base_dept_id");
            params.put("base_dept_id", departmentId);
        }
        return predicates;
    }
}
