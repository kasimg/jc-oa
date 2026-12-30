package com.jc.oa.expense.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.expense.ExpenseConstants;
import com.jc.oa.expense.ExpenseErrorCode;
import com.jc.oa.expense.dto.ExpenseLinkRequest;
import com.jc.oa.expense.entity.ExpenseEntity;
import com.jc.oa.expense.entity.ExpenseVoucherEntity;
import com.jc.oa.expense.mapper.ExpenseRefMapper;
import com.jc.oa.expense.mapper.ExpenseVoucherMapper;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 费用凭证关联规则闸 (ticket 05): 发票/项目报销单/其他补充凭证关联校验;
 * 报销单须存在且仅可关联项目专项费用, 同一报销单不可重复关联到多笔有效费用。
 */
@Component
@RequiredArgsConstructor
public class ExpenseLinkValidator {

    private final ExpenseVoucherMapper voucherMapper;
    private final ExpenseRefMapper refMapper;

    /** 凭证关联归一结果 */
    public record LinkInput(String type, String ref, Long voucherId, BigDecimal amount, String note) {
    }

    /** 凭证关联校验 */
    public LinkInput validate(ExpenseEntity row, ExpenseLinkRequest req) {
        if (req == null) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        String type = OaTexts.trim(req.voucherType());
        String ref = OaTexts.trim(req.voucherRef());
        if (!isVoucherType(type) || !OaTexts.hasText(ref)) {
            throw ExpenseErrorCode.VOUCHER_INVALID.of();
        }
        Long voucherId = ExpenseConstants.VOUCHER_REIM.equals(type) ? reimVoucherId(row, ref) : null;
        if (duplicated(row.getId(), type, ref)) {
            throw ExpenseErrorCode.VOUCHER_DUPLICATE.of();
        }
        return new LinkInput(type, ref, voucherId, optionalAmount(req.amount()), OaTexts.trim(req.note()));
    }

    private Long reimVoucherId(ExpenseEntity row, String reimCode) {
        if (!ExpenseConstants.KIND_PROJECT.equals(row.getKind())) {
            throw ExpenseErrorCode.VOUCHER_INVALID.of();
        }
        ExpenseRefMapper.ReimRef reim = refMapper.reimByCode(reimCode);
        if (reim == null) {
            throw ExpenseErrorCode.VOUCHER_INVALID.of();
        }
        if (linkedElsewhere(row.getId(), reimCode)) {
            throw ExpenseErrorCode.VOUCHER_IN_USE.of();
        }
        return reim.rid();
    }

    private boolean linkedElsewhere(Long expenseId, String reimCode) {
        return voucherMapper.selectCount(Wrappers.<ExpenseVoucherEntity>lambdaQuery()
                .eq(ExpenseVoucherEntity::getVoucherType, ExpenseConstants.VOUCHER_REIM)
                .eq(ExpenseVoucherEntity::getVoucherRef, reimCode)
                .ne(expenseId != null, ExpenseVoucherEntity::getExpenseId, expenseId)) > 0;
    }

    private boolean duplicated(Long expenseId, String type, String ref) {
        return voucherMapper.selectCount(Wrappers.<ExpenseVoucherEntity>lambdaQuery()
                .eq(ExpenseVoucherEntity::getExpenseId, expenseId)
                .eq(ExpenseVoucherEntity::getVoucherType, type)
                .eq(ExpenseVoucherEntity::getVoucherRef, ref)) > 0;
    }

    private static boolean isVoucherType(String type) {
        return ExpenseConstants.VOUCHER_INVOICE.equals(type)
                || ExpenseConstants.VOUCHER_REIM.equals(type)
                || ExpenseConstants.VOUCHER_OTHER.equals(type);
    }

    private BigDecimal optionalAmount(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        BigDecimal value;
        try {
            value = OaTexts.num(OaTexts.trim(raw));
        } catch (NumberFormatException e) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        return OaMoneyUtils.cents(value);
    }
}
