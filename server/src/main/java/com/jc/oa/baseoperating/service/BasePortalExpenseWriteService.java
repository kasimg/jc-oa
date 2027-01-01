package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.entity.BaseExpenseCategoryEntity;
import com.jc.oa.baseoperating.entity.BaseExpenseLogEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingAdjustmentEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.mapper.BaseExpenseCategoryMapper;
import com.jc.oa.baseoperating.mapper.BaseExpenseLogMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingAdjustmentMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingExpenseMapper;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地门户支出审批发起与第二条线经营微调写服务（09 号工单，承接 ADR-0015）：
 * 硬拦截「自营工资支出」手动发起审批；微调层严格 append-only 写入 base_operating_adjustment。
 */
@Service
@RequiredArgsConstructor
public class BasePortalExpenseWriteService {

    public record SubmitApprovalRequest(
            Long baseId, String categoryName, BigDecimal amount, LocalDate occurredOn,
            String attributionMonth, String reason, String payerEntity,
            String payeeName, String payeeBank, String payeeAccount) {
    }

    public record CreateAdjustmentRequest(
            Long baseId, String attributionMonth, String categoryName,
            BigDecimal amount, String reason) {
    }

    public record PortalExpenseRowView(
            Long id, String code, Long baseId, String baseName, String categoryName,
            boolean needPayment, String modeText, BigDecimal amount, BigDecimal netPaid,
            BigDecimal diffAmount, String attributionMonth, String occurredOn, String reason,
            String statusText, boolean voided, BigDecimal adjustmentSum, BigDecimal operatingFinalAmount) {
    }

    public record AdjustmentRowView(
            Long id, Long baseId, String baseName, String attributionMonth, String categoryName,
            BigDecimal amount, String reason, String operatorName, String createdAt) {
    }

    private final BaseAccessScopeService accessScope;
    private final BaseOperatingExpenseMapper expenseMapper;
    private final BaseExpenseCategoryMapper categoryMapper;
    private final BaseExpenseLogMapper expenseLogMapper;
    private final BaseOperatingAdjustmentMapper adjustmentMapper;

    @Transactional
    public PortalExpenseRowView submitExpenseApproval(SubmitApprovalRequest req,
            Long operatorId, String operatorName) {
        if (req == null) {
            throw BaseOperatingErrorCode.BASE_ID_REQUIRED.of();
        }
        accessScope.requireBaseAccess(req.baseId());
        String category = validateFixedCategory(req.categoryName());
        if (BaseOperatingConstants.SELF_OPERATED_PAYROLL_CATEGORY_NAME.equals(category)) {
            throw BaseOperatingErrorCode.PORTAL_SELF_PAYROLL_APPROVAL_FORBIDDEN.of();
        }
        if (req.amount() == null || req.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw BaseOperatingErrorCode.PORTAL_EXPENSE_APPROVAL_AMOUNT_INVALID.of();
        }
        YearMonth month = requireMonth(req.attributionMonth());
        String reason = requireNonBlankReason(req.reason());
        BaseOperatingExpenseEntity entity = buildExpenseEntity(req, category, month, reason, operatorId, operatorName);
        expenseMapper.insert(entity);
        recordSubmitLog(entity.getId(), operatorId, operatorName, reason);
        return toCreatedExpenseView(entity);
    }

    @Transactional
    public AdjustmentRowView createAdjustment(CreateAdjustmentRequest req,
            Long operatorId, String operatorName) {
        if (req == null) {
            throw BaseOperatingErrorCode.BASE_ID_REQUIRED.of();
        }
        accessScope.requireBaseAccess(req.baseId());
        YearMonth month = requireMonth(req.attributionMonth());
        String category = validateFixedCategory(req.categoryName());
        if (req.amount() == null || req.amount().compareTo(BigDecimal.ZERO) == 0) {
            throw BaseOperatingErrorCode.PORTAL_ADJUSTMENT_AMOUNT_ZERO.of();
        }
        String reason = OaTexts.trim(req.reason());
        if (reason.isEmpty()) {
            throw BaseOperatingErrorCode.PORTAL_ADJUSTMENT_REASON_REQUIRED.of();
        }
        BaseExpenseCategoryEntity catEntity = findCategoryByName(category);
        BaseOperatingAdjustmentEntity entity = new BaseOperatingAdjustmentEntity();
        entity.setBaseId(req.baseId());
        entity.setBaseName("");
        entity.setAttributionMonth(month.toString());
        entity.setCategoryId(catEntity == null ? 0L : catEntity.getId());
        entity.setCategoryName(category);
        entity.setAmount(req.amount());
        entity.setReason(reason);
        entity.setOperatorId(operatorId);
        entity.setOperatorName(OaTexts.trim(operatorName));
        entity.stamp(OaTime.now());
        adjustmentMapper.insert(entity);
        return new AdjustmentRowView(
                entity.getId(), entity.getBaseId(), entity.getBaseName(),
                entity.getAttributionMonth(), entity.getCategoryName(), entity.getAmount(),
                entity.getReason(), entity.getOperatorName(),
                entity.getCreatedAt() == null ? "" : entity.getCreatedAt().toString());
    }

    static String validateFixedCategory(String rawCategory) {
        String category = OaTexts.trim(rawCategory);
        if (!BaseOperatingConstants.PORTAL_FIXED_EXPENSE_CATEGORIES.contains(category)) {
            throw BaseOperatingErrorCode.PORTAL_EXPENSE_CATEGORY_INVALID.of();
        }
        return category;
    }

    static YearMonth requireMonth(String rawYm) {
        String trimmed = OaTexts.trim(rawYm);
        if (trimmed.isEmpty()) {
            throw BaseOperatingErrorCode.PORTAL_EXPENSE_MONTH_INVALID.of();
        }
        try {
            return YearMonth.parse(trimmed);
        } catch (DateTimeParseException ex) {
            throw BaseOperatingErrorCode.PORTAL_EXPENSE_MONTH_INVALID.of();
        }
    }

    private BaseOperatingExpenseEntity buildExpenseEntity(SubmitApprovalRequest req, String category,
            YearMonth month, String reason, Long operatorId, String operatorName) {
        LocalDate occurredOn = req.occurredOn() == null ? month.atDay(1) : req.occurredOn();
        BaseExpenseCategoryEntity catEntity = findCategoryByName(category);
        BaseOperatingExpenseEntity entity = new BaseOperatingExpenseEntity();
        entity.setCode("BPEXP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        entity.setBaseId(req.baseId());
        entity.setBaseName("");
        entity.setCategoryId(catEntity == null ? null : catEntity.getId());
        entity.setCategoryName(category);
        entity.setNeedPayment(Boolean.TRUE);
        entity.setAmount(req.amount());
        entity.setOccurredOn(occurredOn);
        entity.setAttributionMonth(month.toString());
        entity.setReason(reason);
        entity.setAttachments("[]");
        entity.setPayerEntity(OaTexts.trim(req.payerEntity()));
        entity.setPayeeName(OaTexts.trim(req.payeeName()));
        entity.setPayeeBank(OaTexts.trim(req.payeeBank()));
        entity.setPayeeAccount(OaTexts.trim(req.payeeAccount()));
        entity.setApplicantUserId(operatorId);
        entity.setApplicantName(OaTexts.trim(operatorName));
        entity.setOperatorUserId(operatorId);
        entity.setOperatorName(OaTexts.trim(operatorName));
        entity.setRecordedAt(OaTime.now());
        entity.setFollowUpStopped(Boolean.FALSE);
        entity.setVoided(Boolean.FALSE);
        return entity;
    }

    private void recordSubmitLog(Long expenseId, Long operatorId, String operatorName, String reason) {
        BaseExpenseLogEntity log = new BaseExpenseLogEntity();
        log.setExpenseId(expenseId);
        log.setAction("PORTAL_SUBMIT_APPROVAL");
        log.setOperatorId(operatorId);
        log.setOperatorName(OaTexts.trim(operatorName));
        log.setReason(reason);
        expenseLogMapper.insert(log);
    }

    private static PortalExpenseRowView toCreatedExpenseView(BaseOperatingExpenseEntity entity) {
        return new PortalExpenseRowView(
                entity.getId(), entity.getCode(), entity.getBaseId(), entity.getBaseName(),
                entity.getCategoryName(), true, "需付款审批", entity.getAmount(),
                BigDecimal.ZERO, entity.getAmount(), entity.getAttributionMonth(),
                entity.getOccurredOn().toString(), entity.getReason(), "待付款",
                false, BigDecimal.ZERO, entity.getAmount());
    }

    private static String requireNonBlankReason(String raw) {
        String reason = OaTexts.trim(raw);
        if (reason.isEmpty()) {
            throw BaseOperatingErrorCode.EXPENSE_APPROVAL_FIELD_INVALID.withPrefix("", "请填写支出事由");
        }
        return reason;
    }

    private BaseExpenseCategoryEntity findCategoryByName(String name) {
        return categoryMapper.selectOne(Wrappers.<BaseExpenseCategoryEntity>lambdaQuery()
                .eq(BaseExpenseCategoryEntity::getName, name)
                .last("LIMIT 1"));
    }
}
