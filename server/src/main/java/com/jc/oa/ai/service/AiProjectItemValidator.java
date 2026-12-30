package com.jc.oa.ai.service;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.dto.AiProjectItemIssueView;
import com.jc.oa.ai.dto.AiProjectItemRequest;
import com.jc.oa.ai.mapper.AiCustomerRefMapper;
import com.jc.oa.ai.mapper.AiEmployeeRefMapper;
import com.jc.oa.ai.mapper.AiProjectOptionsRefMapper;
import com.jc.oa.ai.mapper.AiProjectRefMapper;
import com.jc.oa.ai.mapping.AiEmployeeMapping;
import com.jc.oa.ai.mapping.AiProjectMapping;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.mapping.ProjectMapping;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * AI 项目条目补缺校验 (网页有/后端缺的四条 + 客户可见性): 只产 issues 不抛异常,
 * 既有人员/计价/对接人/环节重叠规则仍由 ProjectWriteService.create 原链产出。
 */
@Component
@RequiredArgsConstructor
public class AiProjectItemValidator {

    private static final String FIELD_PRICING_ROWS = "pricingRows";

    private final AiCustomerRefMapper customerRefs;
    private final AiProjectRefMapper projectRefs;
    private final AiEmployeeRefMapper employeeRefs;
    private final AiProjectOptionsRefMapper optionRefs;
    private final AiAccessValidator access;

    /** 校验一条目, 返回全部命中 issue (按字段校验顺序保序) */
    public List<AiProjectItemIssueView> validate(AiProjectItemRequest item) {
        List<AiProjectItemIssueView> issues = new ArrayList<>();
        Long customerId = validateBasics(item, issues);
        validatePms(item, issues);
        validateBizOwners(item, customerId, issues);
        validateAssistants(item, issues);
        validateDates(item, issues);
        List<String> stages = validateStages(item, issues);
        validatePricingRows(item, stages, issues);
        return issues;
    }

    private Long validateBasics(AiProjectItemRequest item, List<AiProjectItemIssueView> issues) {
        if (item.sourceRef() != null && item.sourceRef().length() > AiConstants.SOURCE_REF_MAX) {
            issues.add(AiProjectMapping.issueOf("sourceRef", AiConstants.CODE_INVALID_INPUT,
                    AiConstants.TEXT_SOURCE_REF_TOO_LONG));
        }
        String name = AiProjectMapping.normalizeName(item.name());
        if (!OaTexts.hasText(name)) {
            issues.add(AiProjectMapping.issueOf("name", AiConstants.CODE_INVALID_INPUT,
                    AiConstants.TEXT_NAME_REQUIRED));
        } else if (name.length() > AiConstants.PROJECT_NAME_MAX) {
            issues.add(AiProjectMapping.issueOf("name", AiConstants.CODE_INVALID_INPUT,
                    AiConstants.TEXT_NAME_TOO_LONG));
        }
        if (!OaTexts.hasText(item.customerId())) {
            issues.add(AiProjectMapping.issueOf("customerId", AiConstants.CODE_INVALID_INPUT,
                    AiConstants.TEXT_CUSTOMER_REQUIRED));
            return null;
        }
        Long cid = OaTexts.longOr(OaTexts.trim(item.customerId()), null);
        if (cid == null || !visibleCustomerIds().contains(cid)) {
            issues.add(AiProjectMapping.issueOf("customerId",
                    AiConstants.CODE_CUSTOMER_NOT_FOUND, AiConstants.TEXT_CUSTOMER_NOT_FOUND));
            return null;
        }
        return cid;
    }

    private Set<Long> visibleCustomerIds() {
        List<AiCustomerRefMapper.CustomerRow> rows = access.visibleList(
                BootstrapKeys.CUSTOMERS, customerRefs.customers());
        Set<Long> ids = new LinkedHashSet<>();
        for (AiCustomerRefMapper.CustomerRow row : rows) {
            if (row.id() != null) {
                ids.add(row.id());
            }
        }
        return ids;
    }

    private void validatePms(AiProjectItemRequest item, List<AiProjectItemIssueView> issues) {
        List<String> pms = ProjectMapping.normalizeExternal(item.pms());
        if (pms.isEmpty()) {
            issues.add(AiProjectMapping.issueOf("pms", AiConstants.CODE_INVALID_INPUT,
                    AiConstants.TEXT_PMS_REQUIRED));
            return;
        }
        Set<String> pool = new LinkedHashSet<>();
        employeeRefs.employees(OaConstants.DEMO_REMARK_PREFIX).stream()
                .filter(AiEmployeeMapping::onDuty)
                .forEach(row -> pool.add(row.displayName()));
        for (String name : pms) {
            if (!pool.contains(name)) {
                issues.add(AiProjectMapping.issueOf("pms",
                        AiConstants.CODE_PERSONNEL_NOT_IN_POOL,
                        AiConstants.TEXT_PERSONNEL_NOT_IN_POOL + ": " + name));
            }
        }
    }

    private void validateBizOwners(AiProjectItemRequest item, Long customerId,
            List<AiProjectItemIssueView> issues) {
        List<String> owners = ProjectMapping.normalizeExternal(item.bizOwners());
        if (owners.isEmpty()) {
            issues.add(AiProjectMapping.issueOf("bizOwners", AiConstants.CODE_INVALID_INPUT,
                    AiConstants.TEXT_BIZ_OWNERS_REQUIRED));
            return;
        }
        if (customerId == null) {
            return;
        }
        List<String> pool = ProjectMapping.csvNameList(projectRefs.customerOwners(customerId));
        if (owners.stream().anyMatch(name -> !pool.contains(name))) {
            issues.add(AiProjectMapping.issueOf("bizOwners",
                    AiConstants.CODE_BIZ_OWNER_NOT_IN_POOL,
                    AiConstants.TEXT_BIZ_OWNER_NOT_IN_POOL, pool));
        }
    }

    private void validateAssistants(AiProjectItemRequest item,
            List<AiProjectItemIssueView> issues) {
        List<String> assistants = ProjectMapping.normalizeExternal(item.assistants());
        if (assistants.isEmpty()) {
            return;
        }
        List<String> pool = ProjectMapping.normalizeExternal(projectRefs.assistantNames());
        if (assistants.stream().anyMatch(name -> !pool.contains(name))) {
            issues.add(AiProjectMapping.issueOf("assistants",
                    AiConstants.CODE_ASSISTANT_NOT_IN_POOL,
                    AiConstants.TEXT_ASSISTANT_NOT_IN_POOL, pool));
        }
    }

    private void validateDates(AiProjectItemRequest item, List<AiProjectItemIssueView> issues) {
        if (!OaTexts.hasText(item.started())) {
            issues.add(AiProjectMapping.issueOf("started", AiConstants.CODE_INVALID_INPUT,
                    AiConstants.TEXT_STARTED_REQUIRED));
        } else if (!validDate(item.started())) {
            issues.add(AiProjectMapping.issueOf("started", AiConstants.CODE_INVALID_INPUT,
                    AiConstants.TEXT_START_DATE_FMT));
        }
        if (OaTexts.hasText(item.deadline()) && !validDate(item.deadline())) {
            issues.add(AiProjectMapping.issueOf("deadline", AiConstants.CODE_INVALID_INPUT,
                    AiConstants.TEXT_DEADLINE_DATE_FMT));
        }
    }

    private static boolean validDate(String raw) {
        String text = OaTexts.trim(raw);
        return text.length() == 10 && OaTime.parseDate(text) != null;
    }

    private List<String> validateStages(AiProjectItemRequest item,
            List<AiProjectItemIssueView> issues) {
        List<String> stages = ProjectMapping.normalizeExternal(item.customerStageIds());
        if (stages.isEmpty()) {
            issues.add(AiProjectMapping.issueOf("customerStageIds",
                    AiConstants.CODE_INVALID_INPUT, AiConstants.TEXT_CUSTOMER_STAGE_REQUIRED));
            return List.of();
        }
        Set<String> existing = new LinkedHashSet<>();
        for (AiProjectOptionsRefMapper.CustomerStageRow row : optionRefs.customerStages()) {
            existing.add(String.valueOf(row.id()));
        }
        if (stages.stream().anyMatch(id -> !existing.contains(id))) {
            issues.add(AiProjectMapping.issueOf("customerStageIds",
                    AiConstants.CODE_CUSTOMER_STAGE_INVALID,
                    AiConstants.TEXT_CUSTOMER_STAGE_INVALID));
        }
        return stages;
    }

    private void validatePricingRows(AiProjectItemRequest item, List<String> stages,
            List<AiProjectItemIssueView> issues) {
        List<ProjectSaveRequest.PricingRow> rows = item.pricingRows();
        if (rows == null || rows.isEmpty()) {
            issues.add(AiProjectMapping.issueOf(FIELD_PRICING_ROWS, AiConstants.CODE_INVALID_INPUT,
                    AiConstants.TEXT_PRICING_ROWS_REQUIRED));
            if (!stages.isEmpty()) {
                issues.add(AiProjectMapping.issueOf(FIELD_PRICING_ROWS,
                        AiConstants.CODE_PRICING_STAGE_ROW_MISSING,
                        AiConstants.TEXT_PRICING_STAGE_ROW_MISSING));
            }
            return;
        }
        for (ProjectSaveRequest.PricingRow row : rows) {
            validatePricingRow(row, stages, issues);
        }
        boolean missing = stages.stream().anyMatch(id -> rows.stream().noneMatch(row ->
                row != null && id.equals(OaTexts.trim(row.customerStage()))));
        if (missing) {
            issues.add(AiProjectMapping.issueOf(FIELD_PRICING_ROWS,
                    AiConstants.CODE_PRICING_STAGE_ROW_MISSING,
                    AiConstants.TEXT_PRICING_STAGE_ROW_MISSING));
        }
    }

    private void validatePricingRow(ProjectSaveRequest.PricingRow row, List<String> stages,
            List<AiProjectItemIssueView> issues) {
        if (row == null) {
            issues.add(AiProjectMapping.issueOf(FIELD_PRICING_ROWS,
                    AiConstants.CODE_PRICING_ROW_INVALID,
                    AiConstants.TEXT_PRICING_ROW_INVALID));
            return;
        }
        validatePricingRowTexts(row, issues);
        String stageId = OaTexts.trim(row.customerStage());
        if (!stages.isEmpty() && !stages.contains(stageId)) {
            issues.add(AiProjectMapping.issueOf(FIELD_PRICING_ROWS,
                    AiConstants.CODE_CUSTOMER_STAGE_INVALID,
                    AiConstants.TEXT_CUSTOMER_STAGE_INVALID));
        }
        if (!OaTexts.hasText(row.type()) || !OaTexts.hasText(row.unit())) {
            issues.add(AiProjectMapping.issueOf(FIELD_PRICING_ROWS,
                    AiConstants.CODE_PRICING_ROW_INVALID,
                    AiConstants.TEXT_PRICING_ROW_INVALID));
        }
    }

    private void validatePricingRowTexts(ProjectSaveRequest.PricingRow row,
            List<AiProjectItemIssueView> issues) {
        if (row.queue() != null && row.queue().length() > AiConstants.QUEUE_MAX) {
            issues.add(AiProjectMapping.issueOf(FIELD_PRICING_ROWS, AiConstants.CODE_INVALID_INPUT,
                    AiConstants.TEXT_QUEUE_TOO_LONG));
        }
        if (row.remark() != null && row.remark().length() > AiConstants.REMARK_MAX) {
            issues.add(AiProjectMapping.issueOf(FIELD_PRICING_ROWS, AiConstants.CODE_INVALID_INPUT,
                    AiConstants.TEXT_REMARK_TOO_LONG));
        }
    }
}
