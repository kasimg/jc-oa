package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.mapper.BaseExpensePaymentMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingExpenseMapper;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地支出收付流水、跟进切换与财务无流水软作废校验器（红线 I-24 外置 Validator）。
 */
@Component
@RequiredArgsConstructor
public class BaseExpensePaymentValidator {

    private final BaseOperatingExpenseMapper expenseMapper;
    private final BaseExpensePaymentMapper paymentMapper;
    private final BaseExpenseValidator expenseValidator;

    /** 已校验的收付流水入参快照 */
    public record ValidatedPaymentInput(LocalDate paidOn, BigDecimal amount, String payAccount, String serialNo) {
    }

    /** 加行级排他锁读取基地支出主表（用于首笔流水与软作废并发互斥） */
    public BaseOperatingExpenseEntity requireExpenseForUpdate(long id) {
        BaseOperatingExpenseEntity row = expenseMapper.selectOne(
                Wrappers.<BaseOperatingExpenseEntity>lambdaQuery()
                        .eq(BaseOperatingExpenseEntity::getId, id)
                        .last(OaConstants.SQL_FOR_UPDATE));
        return BaseOperatingErrorCode.EXPENSE_NOT_FOUND.require(row);
    }

    /** 追加收付流水前置校验 */
    public ValidatedPaymentInput requirePaymentAddable(
            BaseOperatingExpenseEntity entity,
            String paidOnRaw,
            BigDecimal rawAmount,
            String rawPayAccount,
            String rawSerialNo) {
        requireActivePayable(entity, true);
        LocalDate paidOn = expenseValidator.requireDate(paidOnRaw, "实际发生日");
        BigDecimal amount = requireNonZeroAmount(rawAmount);
        String payAccount = requirePayAccount(rawPayAccount);
        String serialNo = requireUniqueSerialNo(rawSerialNo);
        return new ValidatedPaymentInput(paidOn, amount, payAccount, serialNo);
    }

    /** 跟进开关前置校验 */
    public void requireFollowUpOperable(BaseOperatingExpenseEntity entity) {
        requireActivePayable(entity, false);
    }

    /** 财务软作废需付款单前置校验（仅需付款、未作废、历史流水数严格为 0 且原因必填） */
    public String requirePayableVoidable(BaseOperatingExpenseEntity entity, long paymentCount, String rawReason) {
        if (!Boolean.TRUE.equals(entity.getNeedPayment())) {
            throw BaseOperatingErrorCode.EXPENSE_VOID_PAYABLE_ONLY.of();
        }
        if (Boolean.TRUE.equals(entity.getVoided())) {
            throw BaseOperatingErrorCode.EXPENSE_ALREADY_VOIDED.of();
        }
        if (paymentCount > 0) {
            throw BaseOperatingErrorCode.EXPENSE_VOID_HAS_PAYMENTS.of();
        }
        String reason = OaTexts.text(OaTexts.trim(rawReason));
        if (reason.isEmpty()) {
            throw BaseOperatingErrorCode.EXPENSE_VOID_REASON_REQUIRED.of();
        }
        return reason;
    }

    private static void requireActivePayable(BaseOperatingExpenseEntity entity, boolean forPayment) {
        if (!Boolean.TRUE.equals(entity.getNeedPayment())) {
            throw forPayment
                    ? BaseOperatingErrorCode.EXPENSE_PAYMENT_NOT_PAYABLE.of()
                    : BaseOperatingErrorCode.EXPENSE_FOLLOW_UP_NOT_PAYABLE.of();
        }
        if (Boolean.TRUE.equals(entity.getVoided())) {
            throw BaseOperatingErrorCode.EXPENSE_ALREADY_VOIDED.of();
        }
    }

    private static BigDecimal requireNonZeroAmount(BigDecimal rawAmount) {
        if (rawAmount == null) {
            throw BaseOperatingErrorCode.EXPENSE_PAYMENT_AMOUNT_ZERO.of();
        }
        BigDecimal amount = OaMoneyUtils.cents(rawAmount);
        if (amount.compareTo(BigDecimal.ZERO) == 0) {
            throw BaseOperatingErrorCode.EXPENSE_PAYMENT_AMOUNT_ZERO.of();
        }
        return amount;
    }

    private static String requirePayAccount(String rawPayAccount) {
        String payAccount = OaTexts.text(OaTexts.trim(rawPayAccount));
        if (payAccount.isEmpty()) {
            throw BaseOperatingErrorCode.EXPENSE_PAYMENT_ACCOUNT_REQUIRED.of();
        }
        return payAccount;
    }

    private String requireUniqueSerialNo(String rawSerialNo) {
        String serialNo = OaTexts.text(OaTexts.trim(rawSerialNo));
        if (serialNo.isEmpty()) {
            throw BaseOperatingErrorCode.EXPENSE_PAYMENT_SERIAL_REQUIRED.of();
        }
        if (paymentMapper.countBySerialNo(serialNo) > 0) {
            throw BaseOperatingErrorCode.EXPENSE_PAYMENT_SERIAL_DUPLICATE.of(serialNo);
        }
        return serialNo;
    }
}
