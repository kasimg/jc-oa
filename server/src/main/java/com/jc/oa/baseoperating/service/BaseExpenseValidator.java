package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.entity.BaseExpenseCategoryEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.mapper.BaseExpenseCategoryMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingExpenseMapper;
import com.jc.oa.baseoperating.mapping.BaseOperatingExpenseMapping;
import com.jc.oa.baseoperating.mapping.BaseOperatingExpenseMapping.ApprovalExtFold;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 单基地支出校验器（分类启停、金额精度、归属月、终审冻结及仅备案修改/软作废护栏）。
 */
@Component
@RequiredArgsConstructor
public class BaseExpenseValidator {

    private final BaseOperatingExpenseMapper expenseMapper;
    private final BaseExpenseCategoryMapper categoryMapper;
    private final BaseOperatingBaseRefMapper baseRefMapper;

    public BaseOperatingExpenseEntity requireExpense(Long id, Long approvalFormId) {
        if (id != null) {
            BaseOperatingExpenseEntity entity = requireExpense(id);
            if (approvalFormId != null && !Objects.equals(entity.getApprovalFormId(), approvalFormId)) {
                throw BaseOperatingErrorCode.EXPENSE_NOT_FOUND.of();
            }
            return entity;
        }
        if (approvalFormId != null) {
            return requireExpenseByApprovalFormId(approvalFormId);
        }
        throw BaseOperatingErrorCode.EXPENSE_NOT_FOUND.of();
    }

    public BaseOperatingExpenseEntity requireExpense(long id) {
        return BaseOperatingErrorCode.EXPENSE_NOT_FOUND.require(expenseMapper.selectById(id));
    }

    /** 加行级排他锁读取基地支出主表（用于备案修改/软作废及付款流水并发互斥） */
    public BaseOperatingExpenseEntity requireExpenseForUpdate(long id) {
        BaseOperatingExpenseEntity row = expenseMapper.selectOne(
                Wrappers.<BaseOperatingExpenseEntity>lambdaQuery()
                        .eq(BaseOperatingExpenseEntity::getId, id)
                        .last(com.jc.oa.common.base.OaConstants.SQL_FOR_UPDATE));
        return BaseOperatingErrorCode.EXPENSE_NOT_FOUND.require(row);
    }

    public BaseOperatingExpenseEntity requireExpenseByApprovalFormId(long approvalFormId) {
        BaseOperatingExpenseEntity row = expenseMapper.selectOne(
                Wrappers.<BaseOperatingExpenseEntity>lambdaQuery()
                        .eq(BaseOperatingExpenseEntity::getApprovalFormId, approvalFormId)
                        .last("limit 1"));
        return BaseOperatingErrorCode.EXPENSE_NOT_FOUND.require(row);
    }

    public BaseRow requireEnabledBaseRow(long baseId) {
        for (BaseRow row : baseRefMapper.allBases()) {
            if (row.id() == baseId && row.operatingEnabled()) {
                return row;
            }
        }
        throw BaseOperatingErrorCode.BASE_NOT_ENABLED.of();
    }

    public BaseExpenseCategoryEntity requireEnabledCategory(long categoryId, Long allowDisabledId) {
        BaseExpenseCategoryEntity cat = BaseOperatingErrorCode.EXPENSE_CATEGORY_NOT_FOUND.require(
                categoryMapper.selectById(categoryId));
        if (Boolean.FALSE.equals(cat.getEnabled()) && !cat.getId().equals(allowDisabledId)) {
            throw BaseOperatingErrorCode.EXPENSE_CATEGORY_DISABLED.of();
        }
        return cat;
    }

    public BaseExpenseCategoryEntity requireEnabledCategoryByName(String rawName) {
        String name = OaTexts.text(OaTexts.trim(rawName));
        if (BaseOperatingConstants.FORBIDDEN_CATEGORY_NAME.equals(name)) {
            throw BaseOperatingErrorCode.EXPENSE_CATEGORY_FORBIDDEN.of();
        }
        BaseExpenseCategoryEntity cat = categoryMapper.selectOne(
                Wrappers.<BaseExpenseCategoryEntity>lambdaQuery()
                        .eq(BaseExpenseCategoryEntity::getName, name)
                        .last("limit 1"));
        if (cat == null) {
            throw BaseOperatingErrorCode.EXPENSE_CATEGORY_NOT_FOUND.of();
        }
        if (Boolean.FALSE.equals(cat.getEnabled())) {
            throw BaseOperatingErrorCode.EXPENSE_CATEGORY_DISABLED.of();
        }
        return cat;
    }

    public BaseExpenseCategoryEntity findCategoryByNameLenient(String rawName) {
        String name = OaTexts.text(OaTexts.trim(rawName));
        return categoryMapper.selectOne(
                Wrappers.<BaseExpenseCategoryEntity>lambdaQuery()
                        .eq(BaseExpenseCategoryEntity::getName, name)
                        .last("limit 1"));
    }

    public BigDecimal requirePositiveAmount(BigDecimal raw) {
        if (raw == null) {
            throw BaseOperatingErrorCode.EXPENSE_AMOUNT_INVALID.of();
        }
        BigDecimal cents = OaMoneyUtils.cents(raw);
        if (cents.compareTo(BigDecimal.ZERO) <= 0) {
            throw BaseOperatingErrorCode.EXPENSE_AMOUNT_INVALID.of();
        }
        return cents;
    }

    public LocalDate requireDate(String raw, String fieldLabel) {
        LocalDate parsed = OaTime.parseDate(OaTexts.trim(raw));
        if (parsed == null) {
            throw BaseOperatingErrorCode.EXPENSE_APPROVAL_FIELD_INVALID.of(
                    fieldLabel + "格式须为 yyyy-MM-dd");
        }
        return parsed;
    }

    public LocalDate optionalDate(String raw, String fieldLabel) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        return requireDate(raw, fieldLabel);
    }

    public String resolveAttributionMonth(String rawMonth, LocalDate occurredOn) {
        if (!OaTexts.hasText(rawMonth)) {
            return BaseOperatingExpenseMapping.monthOf(occurredOn);
        }
        String trimmed = OaTexts.trim(rawMonth);
        if (!BaseOperatingExpenseMapping.validMonth(trimmed)) {
            throw BaseOperatingErrorCode.EXPENSE_MONTH_INVALID.of();
        }
        return trimmed;
    }

    /** 仅备案修改前置闸：需付款审批单整单冻结禁改；已作废禁改 */
    public void requireFilingEditable(BaseOperatingExpenseEntity entity) {
        if (Boolean.TRUE.equals(entity.getNeedPayment()) || entity.getApprovalFormId() != null) {
            throw BaseOperatingErrorCode.EXPENSE_APPROVAL_FROZEN.of();
        }
        if (Boolean.TRUE.equals(entity.getVoided())) {
            throw BaseOperatingErrorCode.EXPENSE_ALREADY_VOIDED.of();
        }
    }

    /** 仅备案软作废前置闸：仅限仅备案记录且未作废，作废原因必填 */
    public String requireFilingVoidable(BaseOperatingExpenseEntity entity, String rawReason) {
        if (Boolean.TRUE.equals(entity.getNeedPayment()) || entity.getApprovalFormId() != null) {
            throw BaseOperatingErrorCode.EXPENSE_FILING_VOID_ONLY.of();
        }
        if (Boolean.TRUE.equals(entity.getVoided())) {
            throw BaseOperatingErrorCode.EXPENSE_ALREADY_VOIDED.of();
        }
        String reason = OaTexts.text(OaTexts.trim(rawReason));
        if (reason.isEmpty()) {
            throw BaseOperatingErrorCode.EXPENSE_VOID_REASON_REQUIRED.of();
        }
        return reason;
    }

    /** 2140 基地支出申请表提交前全快照校验（任一缺失或越权整体回滚审批发起） */
    public void validateApprovalSubmit(ApprovalExtFold fold, BigDecimal amount, BaseAccessScopeService scopeService) {
        scopeService.requireBaseAccess(fold.baseId());
        requireEnabledCategoryByName(fold.categoryName());
        requirePositiveAmount(amount);
        LocalDate occurredOn = requireDate(fold.occurredOnRaw(), "发生日期");
        resolveAttributionMonth(fold.attributionMonthRaw(), occurredOn);
        requireText(fold.reason(), "事由");
        requireText(fold.payerEntity(), "付款主体");
        requireText(fold.payeeName(), "收款方");
        requireText(fold.payeeBank(), "收款银行");
        requireText(fold.payeeAccount(), "收款账号");
        optionalDate(fold.expectedPayDateRaw(), "期望付款日");
    }

    private static void requireText(String raw, String fieldLabel) {
        if (!OaTexts.hasText(raw)) {
            throw BaseOperatingErrorCode.EXPENSE_APPROVAL_FIELD_INVALID.of("请填写" + fieldLabel);
        }
    }
}
