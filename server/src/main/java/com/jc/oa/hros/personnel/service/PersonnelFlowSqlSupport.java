package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 人事流程与台账公共 SQL 谓词装配 (与交叉分面共享同一基础表与组织数据范围)。
 */
final class PersonnelFlowSqlSupport {

    static final String TRANSFERS_FROM = "hros_employee_transfer t"
            + " LEFT JOIN hros_employee e ON e.id = t.employee_id AND e.deleted = false"
            + " LEFT JOIN hros_department od ON od.id = t.old_department_id AND od.deleted = false"
            + " LEFT JOIN hros_department nd ON nd.id = t.new_department_id AND nd.deleted = false"
            + " LEFT JOIN hros_position op ON op.id = t.old_position_id AND op.deleted = false"
            + " LEFT JOIN hros_position np ON np.id = t.new_position_id AND np.deleted = false";
    static final String TRANSFERS_ORDER = "t.id DESC";

    static final String ON_LEAVE_FROM = "hros_employee e"
            + " JOIN LATERAL ("
            + "   SELECT l.id, l.leave_date, l.leave_type, l.leave_reason, l.remark,"
            + "          l.approval_form_id"
            + "   FROM hros_employee_leave l"
            + "   WHERE l.employee_id = e.id AND l.deleted = false AND l.confirm_status = 0"
            + "   ORDER BY l.id DESC LIMIT 1"
            + " ) l ON true"
            + " LEFT JOIN hros_department d ON d.id = e.department_id AND d.deleted = false"
            + " LEFT JOIN hros_position p ON p.id = e.position_id AND p.deleted = false"
            + " LEFT JOIN hros_approval_form af ON af.id = l.approval_form_id AND af.deleted = false";
    static final String ON_LEAVE_ORDER = "e.id DESC";

    static final String RECYCLE_FROM = "hros_emp_recycle r";
    static final String RECYCLE_ORDER = "r.delete_dt DESC, r.id DESC";

    static final String HISTORY_FROM = "hros_emp_history h";
    static final String HISTORY_ORDER = "h.add_dt DESC, h.id DESC";

    static final String PROBATIONS_FROM = "hros_employee e"
            + " LEFT JOIN hros_department d ON d.id = e.department_id AND d.deleted = false"
            + " LEFT JOIN hros_position p ON p.id = e.position_id AND p.deleted = false"
            + " LEFT JOIN LATERAL ("
            + "   SELECT ft.approval_form_id FROM hros_emp_formal_task ft"
            + "   WHERE ft.employee_id = e.id AND ft.deleted = false AND ft.status = 0"
            + "   ORDER BY ft.id DESC LIMIT 1"
            + " ) ft ON true"
            + " LEFT JOIN hros_approval_form af ON af.id = ft.approval_form_id AND af.deleted = false";
    static final String PROBATIONS_ORDER =
            "CAST(e.hire_date + (e.probation_months * interval '1 month') AS DATE) ASC, e.id ASC";

    static final String CAREERS_FROM = "hros_emp_career c"
            + " LEFT JOIN hros_department d ON d.id = c.dep_id AND d.deleted = false"
            + " LEFT JOIN hros_position p ON p.id = c.position_id AND p.deleted = false"
            + " LEFT JOIN hros_job_level jl ON jl.id = c.job_level_id AND jl.deleted = false";
    static final String CAREERS_ORDER = "c.start_dt DESC, c.id DESC";

    private static final String PARAM_SCOPE = "base_scope_ids";
    private static final String PARAM_KW = "base_kw";
    private static final String PARAM_EMP = "base_emp_id";

    private PersonnelFlowSqlSupport() {
    }

    static List<String> transferPredicates(Long employeeId, Integer taskStatus, Set<Long> visible,
            Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("t.deleted = false");
        appendScope("t.employee_id", visible, predicates, params);
        if (employeeId != null) {
            predicates.add("t.employee_id = :" + PARAM_EMP);
            params.put(PARAM_EMP, employeeId);
        }
        if (taskStatus != null) {
            predicates.add("t.status = :base_status");
            params.put("base_status", taskStatus - 1);
        }
        return predicates;
    }

    static List<String> onLeavePredicates(String keyword, Set<Long> visible,
            Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("e.deleted = false AND e.work_status = 3");
        appendScope("e.id", visible, predicates, params);
        appendEmpKeyword("e", keyword, predicates, params);
        return predicates;
    }

    static List<String> recyclePredicates(Set<Long> visible, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("r.deleted = false");
        appendScope("r.employee_id", visible, predicates, params);
        return predicates;
    }

    static List<String> historyPredicates(Long employeeId, String keyword, Set<Long> visible,
            Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("h.deleted = false");
        appendScope("h.employee_id", visible, predicates, params);
        if (employeeId != null) {
            predicates.add("h.employee_id = :" + PARAM_EMP);
            params.put(PARAM_EMP, employeeId);
        }
        String like = OaTexts.trim(keyword);
        if (OaTexts.hasText(like)) {
            params.put(PARAM_KW, "%" + TableFilterSqlSupport.escapeLike(
                    like.toLowerCase(Locale.ROOT)) + "%");
            predicates.add("(LOWER(COALESCE(h.content, '')) LIKE :" + PARAM_KW + " ESCAPE '\\'"
                    + " OR LOWER(COALESCE(h.remark, '')) LIKE :" + PARAM_KW + " ESCAPE '\\')");
        }
        return predicates;
    }

    static List<String> probationPredicates(LocalDate remindEnd, Set<Long> visible,
            Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("e.deleted = false AND e.work_status = 1"
                + " AND e.hire_date IS NOT NULL AND e.probation_months IS NOT NULL"
                + " AND e.probation_months > 0"
                + " AND CAST(e.hire_date + (e.probation_months * interval '1 month') AS DATE)"
                + " <= :base_remind_end");
        params.put("base_remind_end", remindEnd);
        appendScope("e.id", visible, predicates, params);
        return predicates;
    }

    static List<String> careerPredicates(Long employeeId, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("c.deleted = false AND c.employee_id = :" + PARAM_EMP);
        params.put(PARAM_EMP, employeeId);
        return predicates;
    }

    static void appendScope(String col, Set<Long> visible, List<String> predicates,
            Map<String, Object> params) {
        if (visible != null) {
            predicates.add(col + " IN (:" + PARAM_SCOPE + ")");
            params.put(PARAM_SCOPE, visible);
        }
    }

    static void appendEmpKeyword(String alias, String keyword, List<String> predicates,
            Map<String, Object> params) {
        String like = OaTexts.trim(keyword);
        if (OaTexts.hasText(like)) {
            params.put(PARAM_KW, "%" + TableFilterSqlSupport.escapeLike(
                    like.toLowerCase(Locale.ROOT)) + "%");
            predicates.add("(LOWER(COALESCE(" + alias + ".emp_name, '')) LIKE :"
                    + PARAM_KW + " ESCAPE '\\'"
                    + " OR LOWER(COALESCE(" + alias + ".emp_no, '')) LIKE :"
                    + PARAM_KW + " ESCAPE '\\')");
        }
    }
}
