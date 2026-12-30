package com.jc.oa.hros.contract.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import com.jc.oa.hros.contract.ContractConstants;
import com.jc.oa.hros.contract.enums.EmpContractStatusEnum;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 合同台账基础 SQL 谓词装配 (与交叉分面共享同一基础表与组织数据范围)。
 */
final class ContractSqlSupport {

    static final String FROM_SQL = "hros_emp_contract c"
            + " LEFT JOIN hros_employee e ON e.id = c.employee_id AND e.deleted = false"
            + " LEFT JOIN hros_department d ON d.id = e.department_id AND d.deleted = false"
            + " LEFT JOIN hros_position p ON p.id = e.position_id AND p.deleted = false"
            + " LEFT JOIN hros_contract_type ct ON ct.id = c.contract_type_id AND ct.deleted = false"
            + " LEFT JOIN hros_contract_company cc ON cc.id = c.contract_company_id AND cc.deleted = false";
    static final String DEFAULT_ORDER_BY = "c.end_date ASC NULLS LAST, c.id DESC";
    static final String ID_EXPR = "c.id";

    private static final String PARAM_TODAY = "base_today";
    private static final String PARAM_SOON_END = "base_soon_end";
    private static final String PARAM_ST_ACTIVE = "base_st_active";
    private static final String PARAM_ST_NOT_STARTED = "base_st_not_started";

    private ContractSqlSupport() {
    }

    static List<String> buildBasePredicates(boolean onlyOpen, String keyword, String typeId,
            String companyId, String rawStatus, String expiring, String employeeId,
            int expiringSoonDays, Set<Long> visible, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("c.deleted = false");
        if (visible != null) {
            predicates.add("c.employee_id IN (:base_scope_ids)");
            params.put("base_scope_ids", visible);
        }
        if (onlyOpen) {
            predicates.add("c.status IN (0, 2, 3)");
        }
        addEq(predicates, params, "c.contract_type_id", "base_type_id",
                OrgIdUtils.parseOrNull(typeId));
        addEq(predicates, params, "c.contract_company_id", "base_company_id",
                OrgIdUtils.parseOrNull(companyId));
        addEq(predicates, params, "c.employee_id", "base_emp_id",
                OrgIdUtils.parseOrNull(employeeId));
        LocalDate today = OaTime.today();
        appendStatusPredicate(parseStatus(rawStatus), today, predicates, params);
        appendExpiringPredicate(expiring, today, expiringSoonDays, predicates, params);
        appendKeywordPredicate(keyword, predicates, params);
        return predicates;
    }

    private static void appendStatusPredicate(Integer status, LocalDate today,
            List<String> predicates, Map<String, Object> params) {
        if (status == null) {
            return;
        }
        params.put(PARAM_ST_ACTIVE, EmpContractStatusEnum.ACTIVE.code());
        params.put(PARAM_ST_NOT_STARTED, EmpContractStatusEnum.NOT_STARTED.code());
        params.put(PARAM_TODAY, today);
        if (status == EmpContractStatusEnum.ACTIVE.code()) {
            predicates.add("c.status IN (:" + PARAM_ST_ACTIVE + ", :" + PARAM_ST_NOT_STARTED
                    + ") AND c.start_date <= :" + PARAM_TODAY
                    + " AND (c.end_date IS NULL OR c.end_date >= :" + PARAM_TODAY + ")");
        } else if (status == EmpContractStatusEnum.EXPIRED.code()) {
            predicates.add("(c.status = 2 OR (c.status IN (:" + PARAM_ST_ACTIVE + ", :"
                    + PARAM_ST_NOT_STARTED + ") AND c.end_date < :" + PARAM_TODAY + "))");
        } else if (status == EmpContractStatusEnum.NOT_STARTED.code()) {
            predicates.add("c.status = :" + PARAM_ST_NOT_STARTED + " AND c.start_date > :"
                    + PARAM_TODAY);
        } else {
            predicates.add("c.status = :base_exact_status");
            params.put("base_exact_status", status);
        }
    }

    private static void appendExpiringPredicate(String expiring, LocalDate today,
            int expiringSoonDays, List<String> predicates, Map<String, Object> params) {
        if (!isTrue(expiring)) {
            return;
        }
        params.put("base_exp_active", EmpContractStatusEnum.ACTIVE.code());
        params.put("base_exp_ns", EmpContractStatusEnum.NOT_STARTED.code());
        params.put(PARAM_TODAY, today);
        params.put(PARAM_SOON_END, today.plusDays(expiringSoonDays + 1L));
        predicates.add("c.status IN (:base_exp_active, :base_exp_ns)"
                + " AND c.end_date IS NOT NULL AND c.end_date >= :" + PARAM_TODAY
                + " AND c.end_date < :" + PARAM_SOON_END);
    }

    private static void appendKeywordPredicate(String keyword, List<String> predicates,
            Map<String, Object> params) {
        String trimmed = OaTexts.trim(keyword);
        if (!OaTexts.hasText(trimmed)) {
            return;
        }
        params.put("base_kw", "%" + TableFilterSqlSupport.escapeLike(
                trimmed.toLowerCase(Locale.ROOT)) + "%");
        predicates.add("(LOWER(COALESCE(e.emp_name, '')) LIKE :base_kw ESCAPE '\\'"
                + " OR LOWER(COALESCE(e.emp_no, '')) LIKE :base_kw ESCAPE '\\'"
                + " OR LOWER(COALESCE(e.mobile, '')) LIKE :base_kw ESCAPE '\\'"
                + " OR LOWER(COALESCE(c.contract_no, '')) LIKE :base_kw ESCAPE '\\')");
    }

    private static void addEq(List<String> predicates, Map<String, Object> params,
            String col, String key, Object val) {
        if (val != null) {
            predicates.add(col + " = :" + key);
            params.put(key, val);
        }
    }

    private static Integer parseStatus(String raw) {
        return OaTexts.hasText(raw) ? OaTexts.intOr(OaTexts.trim(raw), null) : null;
    }

    private static boolean isTrue(String raw) {
        return ContractConstants.FLAG_TRUE.equals(raw) || Boolean.parseBoolean(raw);
    }
}
