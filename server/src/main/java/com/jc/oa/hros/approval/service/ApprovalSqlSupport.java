package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import com.jc.oa.hros.approval.dto.ApprovalListFilterRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 审批中心三分页列表与交叉分面共享基础 SQL 谓词装配 (保障主查询与分面聚合严格同可见范围)。
 */
public final class ApprovalSqlSupport {

    public static final String APPLICANT_NAME_EXPR =
            "NULLIF(BTRIM(COALESCE(NULLIF(BTRIM(u.nickname), ''), emp.emp_name, u.username)), '')";

    public static final String FORM_FROM_SQL = "hros_approval_form f"
            + " LEFT JOIN sys_user u ON u.id = f.applicant_user_id AND u.deleted = false"
            + " LEFT JOIN hros_employee emp ON emp.sys_user_id = u.id AND emp.deleted = false";

    public static final String HANDLED_FROM_SQL = "hros_approval_step s"
            + " JOIN hros_approval_form f ON f.id = s.form_id AND f.deleted = false"
            + " LEFT JOIN sys_user u ON u.id = f.applicant_user_id AND u.deleted = false"
            + " LEFT JOIN hros_employee emp ON emp.sys_user_id = u.id AND emp.deleted = false";

    public static final String DEFAULT_FORM_ORDER_BY = "f.id DESC";
    public static final String DEFAULT_HANDLED_ORDER_BY = "s.acted_at DESC, s.id DESC";

    private static final String PARAM_USER_ID = "base_user_id";

    private ApprovalSqlSupport() {
    }

    /** 待我审批基础谓词: 审批中且当前待处理人或当前节点含我。 */
    public static List<String> buildTodoPredicates(long approverUserId,
            ApprovalListFilterRequest filter, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("f.deleted = false");
        predicates.add("f.status = 1");
        params.put(PARAM_USER_ID, approverUserId);
        predicates.add("(f.current_approver_user_id = :" + PARAM_USER_ID
                + " OR EXISTS (SELECT 1 FROM hros_approval_step s"
                + " WHERE s.form_id = f.id AND s.deleted = false"
                + " AND s.node_kind = 1 AND s.action IS NULL"
                + " AND s.seq = f.current_seq"
                + " AND s.approver_user_id = :" + PARAM_USER_ID + "))");
        appendCommonFormPredicates(filter, predicates, params);
        return predicates;
    }

    /** 我发起的基础谓词: 仅限本人发起。 */
    public static List<String> buildMinePredicates(long applicantUserId,
            ApprovalListFilterRequest filter, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("f.deleted = false");
        params.put(PARAM_USER_ID, applicantUserId);
        predicates.add("f.applicant_user_id = :" + PARAM_USER_ID);
        appendCommonFormPredicates(filter, predicates, params);
        return predicates;
    }

    /** 管理员全局视角基础谓词 (调用方须先经 ApprovalAdminValidator 放行)。 */
    public static List<String> buildAllPredicates(ApprovalListFilterRequest filter,
            Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("f.deleted = false");
        appendCommonFormPredicates(filter, predicates, params);
        return predicates;
    }

    /** 已处理基础谓词: 我动作过的节点一行一条。 */
    public static List<String> buildHandledPredicates(long approverUserId,
            ApprovalListFilterRequest filter, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("s.deleted = false");
        params.put(PARAM_USER_ID, approverUserId);
        predicates.add("s.approver_user_id = :" + PARAM_USER_ID);
        predicates.add("s.action IS NOT NULL");
        appendCommonFormPredicates(filter, predicates, params);
        return predicates;
    }

    private static void appendCommonFormPredicates(ApprovalListFilterRequest filter,
            List<String> predicates, Map<String, Object> params) {
        if (filter.formType() != null) {
            predicates.add("f.form_type = :base_form_type");
            params.put("base_form_type", filter.formType());
        }
        if (filter.status() != null) {
            predicates.add("f.status = :base_status");
            params.put("base_status", filter.status());
        }
        if (OaTexts.hasText(filter.kw())) {
            String trimmed = OaTexts.trim(filter.kw());
            params.put("base_kw", "%" + TableFilterSqlSupport.escapeLike(trimmed.toLowerCase(Locale.ROOT)) + "%");
            predicates.add("(LOWER(CAST(f.id AS TEXT)) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(f.reason, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(" + APPLICANT_NAME_EXPR + ", '')) LIKE :base_kw ESCAPE '\\')");
        }
    }
}
