package com.jc.oa.ai.mapping;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiProjectItemIssueView;
import com.jc.oa.ai.dto.AiProjectItemRequest;
import com.jc.oa.ai.dto.AiProjectItemView;
import com.jc.oa.common.web.BizException;
import com.jc.oa.common.web.ErrorCode;
import com.jc.oa.project.ProjectErrorCode;
import java.util.List;
import java.util.Map;

/**
 * AI 口业务异常安全翻译单表: ProjectErrorCode/BizException → SKIPPED / 逐项 issue / FAILED,
 * 固定安全句绝不透传原始 message (尤其 PRJ-0036 命中客户名与代号)。
 */
public final class AiProjectFailureMapping {

    private static final String FIELD_CUSTOMER_STAGE_IDS = "customerStageIds";
    private static final String FIELD_PRICING_ROWS = "pricingRows";

    private record FixedIssue(String field, String code, String message) {
    }

    private static final Map<ProjectErrorCode, FixedIssue> FIXED_ISSUES = Map.ofEntries(
            Map.entry(ProjectErrorCode.NAME_LEAK,
                    new FixedIssue("name", AiConstants.CODE_PROJECT_NAME_CONTAINS_CUSTOMER,
                            AiConstants.TEXT_NAME_LEAK)),
            Map.entry(ProjectErrorCode.START_DATE_FMT,
                    new FixedIssue("started", AiConstants.CODE_INVALID_INPUT,
                            AiConstants.TEXT_START_DATE_FMT)),
            Map.entry(ProjectErrorCode.PERIOD_BAD,
                    new FixedIssue("deadline", AiConstants.CODE_INVALID_INPUT,
                            AiConstants.TEXT_PERIOD_BAD)),
            Map.entry(ProjectErrorCode.PM_REQUIRED,
                    new FixedIssue("pms", AiConstants.CODE_INVALID_INPUT,
                            AiConstants.TEXT_PM_REQUIRED)),
            Map.entry(ProjectErrorCode.BIZ_OWNER_REQUIRED,
                    new FixedIssue("bizOwners", AiConstants.CODE_INVALID_INPUT,
                            AiConstants.TEXT_BIZ_OWNER_REQUIRED)),
            Map.entry(ProjectErrorCode.CONTACTS_OUTSIDE,
                    new FixedIssue("customerContacts", AiConstants.CODE_CONTACT_NOT_IN_CUSTOMER,
                            AiConstants.TEXT_CONTACT_NOT_IN_CUSTOMER)),
            Map.entry(ProjectErrorCode.CUSTOMER_STAGE_REQUIRED,
                    new FixedIssue(FIELD_CUSTOMER_STAGE_IDS,
                            AiConstants.CODE_CUSTOMER_STAGE_INVALID,
                            AiConstants.TEXT_CUSTOMER_STAGE_INVALID)),
            Map.entry(ProjectErrorCode.CUSTOMER_STAGE_MISSING,
                    new FixedIssue(FIELD_CUSTOMER_STAGE_IDS,
                            AiConstants.CODE_CUSTOMER_STAGE_INVALID,
                            AiConstants.TEXT_CUSTOMER_STAGE_INVALID)),
            Map.entry(ProjectErrorCode.CUSTOMER_STAGE_BAD,
                    new FixedIssue(FIELD_CUSTOMER_STAGE_IDS,
                            AiConstants.CODE_CUSTOMER_STAGE_INVALID,
                            AiConstants.TEXT_CUSTOMER_STAGE_INVALID)),
            Map.entry(ProjectErrorCode.CUSTOMER_STAGE_STAGE_DUP,
                    new FixedIssue(FIELD_CUSTOMER_STAGE_IDS,
                            AiConstants.CODE_CUSTOMER_STAGE_INVALID,
                            AiConstants.TEXT_CUSTOMER_STAGE_INVALID)),
            Map.entry(ProjectErrorCode.PRICING_ROW_STAGE_BAD,
                    new FixedIssue(FIELD_PRICING_ROWS, AiConstants.CODE_CUSTOMER_STAGE_INVALID,
                            AiConstants.TEXT_CUSTOMER_STAGE_INVALID)),
            Map.entry(ProjectErrorCode.PRICING_LINE_INCOMPLETE,
                    new FixedIssue(FIELD_PRICING_ROWS, AiConstants.CODE_PRICING_ROW_INVALID,
                            AiConstants.TEXT_PRICING_ROW_INVALID)),
            Map.entry(ProjectErrorCode.PRICING_LINE_VALUE_NOT_IN_DICT,
                    new FixedIssue(FIELD_PRICING_ROWS, AiConstants.CODE_PRICING_ROW_INVALID,
                            AiConstants.TEXT_PRICING_ROW_INVALID)),
            Map.entry(ProjectErrorCode.COMBO_DUP,
                    new FixedIssue(FIELD_PRICING_ROWS, AiConstants.CODE_PRICING_ROW_INVALID,
                            AiConstants.TEXT_PRICING_ROW_INVALID)),
            Map.entry(ProjectErrorCode.STAGE_OUTSIDE,
                    new FixedIssue(FIELD_PRICING_ROWS, AiConstants.CODE_PRICING_ROW_INVALID,
                            AiConstants.TEXT_PRICING_ROW_INVALID)));

    private AiProjectFailureMapping() {
    }

    /** 业务异常 → 逐项结果 (bizOwners/assistants 为对应候选池, 供 BIZ/ASSISTANT 池类错误回传) */
    public static AiProjectItemView itemOf(AiProjectItemRequest item, BizException e,
            List<String> bizOwners, List<String> assistants) {
        String ref = item.sourceRef();
        ErrorCode code = e.getErrorCode();
        if (!(code instanceof ProjectErrorCode pe)) {
            return AiProjectMapping.invalidItem(ref);
        }
        if (pe == ProjectErrorCode.NAME_DUP || pe == ProjectErrorCode.NAME_DUP_RACE) {
            return AiProjectMapping.skippedItem(ref);
        }
        if (pe == ProjectErrorCode.CODE_DUP) {
            return AiProjectMapping.failedItem(ref, AiErrorCode.SYSTEM_ERROR.message());
        }
        return issueItem(ref, pe, bizOwners, assistants);
    }

    private static AiProjectItemView issueItem(String ref, ProjectErrorCode pe,
            List<String> bizOwners, List<String> assistants) {
        if (pe == ProjectErrorCode.BIZ_POOL_UNAVAILABLE
                || pe == ProjectErrorCode.BIZ_OWNER_NOT_IN_POOL) {
            return issue(ref, "bizOwners", AiConstants.CODE_BIZ_OWNER_NOT_IN_POOL,
                    AiConstants.TEXT_BIZ_OWNER_NOT_IN_POOL, bizOwners);
        }
        if (pe == ProjectErrorCode.ASSISTANT_NOT_IN_POOL) {
            return issue(ref, "assistants", AiConstants.CODE_ASSISTANT_NOT_IN_POOL,
                    AiConstants.TEXT_ASSISTANT_NOT_IN_POOL, assistants);
        }
        FixedIssue fixed = FIXED_ISSUES.get(pe);
        if (fixed == null) {
            return AiProjectMapping.invalidItem(ref);
        }
        return issue(ref, fixed.field(), fixed.code(), fixed.message(), List.of());
    }

    private static AiProjectItemView issue(String ref, String field, String code, String message,
            List<String> candidates) {
        AiProjectItemIssueView issue = AiProjectMapping.issueOf(field, code, message, candidates);
        return AiProjectMapping.needsInputItem(ref, List.of(issue));
    }
}
