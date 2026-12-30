package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.mapping.BaseOperatingExpenseMapping;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * 基地经营微调层校验器（红线 I-24 外置 Validator）：校验归属月格式、非零正负金额及必填原因。
 */
@Component
public class BaseOperatingAdjustmentValidator {

    /** 校验并归一归属月（必须为 yyyy-MM） */
    public String requireValidMonth(String rawMonth) {
        String month = OaTexts.text(OaTexts.trim(rawMonth));
        if (!BaseOperatingExpenseMapping.validMonth(month)) {
            throw BaseOperatingErrorCode.EXPENSE_MONTH_INVALID.of();
        }
        return month;
    }

    /** 校验可选筛选月份（非空时必须为 yyyy-MM） */
    public String optionalValidMonth(String rawMonth) {
        if (!OaTexts.hasText(rawMonth)) {
            return null;
        }
        return requireValidMonth(rawMonth);
    }

    /** 校验带正负号微调金额（HALF_UP 到分，不能为 0） */
    public BigDecimal requireNonZeroSignedAmount(BigDecimal rawAmount) {
        if (rawAmount == null) {
            throw BaseOperatingErrorCode.ADJUSTMENT_AMOUNT_ZERO.of();
        }
        BigDecimal cents = OaMoneyUtils.cents(rawAmount);
        if (cents.compareTo(BigDecimal.ZERO) == 0) {
            throw BaseOperatingErrorCode.ADJUSTMENT_AMOUNT_ZERO.of();
        }
        return cents;
    }

    /** 校验必填微调原因（拒空白） */
    public String requireReason(String rawReason) {
        String reason = OaTexts.text(OaTexts.trim(rawReason));
        if (reason.isEmpty()) {
            throw BaseOperatingErrorCode.ADJUSTMENT_REASON_REQUIRED.of();
        }
        return reason;
    }
}
