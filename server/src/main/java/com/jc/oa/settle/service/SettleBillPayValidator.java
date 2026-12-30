package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.stereotype.Component;

/**
 * 分次付款登记校验 (/bill-pay-register, 规则外置照 ContractSaveValidator 形):
 * 状态闸 {待付款, 支付中} → STL-0002; 日期必填合法 → STL-0005; 金额非正 → STL-0005、
 * 超待付 → STL-0040 (待付 = amount - paid_amount, 前端 checkPayRegister 同判据)。
 */
@Component
public class SettleBillPayValidator {

    /** 状态闸: 仅待付款/支付中可登记 (已付清/失败/链上态一律 STL-0002) */
    public void checkState(SettleBillEntity bill) {
        Integer s = bill.getStatus();
        if (!Integer.valueOf(SettleConstants.BILL_STATUS_UNPAID).equals(s)
                && !Integer.valueOf(SettleConstants.BILL_STATUS_PAYING).equals(s)) {
            throw SettleErrorCode.BAD_STATE.of();
        }
    }

    /** 付款日期: 必填 + ISO yyyy-MM-dd 合法 (允许补录, 不设未来限制) */
    public LocalDate checkDate(String date) {
        String raw = OaTexts.trim(date);
        if (raw.isEmpty()) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException e) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
    }

    /** 金额: >0、小数不超过两位且 ≤ 待付; 返回归一化到分的入账金额 */
    public BigDecimal checkAmount(SettleBillEntity bill, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0
                || amount.stripTrailingZeros().scale() > OaMoneyUtils.CENT_SCALE) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        BigDecimal cents = OaMoneyUtils.cents(amount);
        BigDecimal unpaid = unpaidOf(bill);
        if (cents.compareTo(unpaid) > 0) {
            throw SettleErrorCode.PAY_EXCEEDS_UNPAID.of(SettleMapping.money(unpaid));
        }
        return cents;
    }

    /** 整额标记付款/标记支付成功前: 待付须大于零, 返回待付额 */
    public BigDecimal requirePositiveUnpaid(SettleBillEntity bill) {
        BigDecimal unpaid = unpaidOf(bill);
        if (unpaid.signum() <= 0) {
            throw SettleErrorCode.BAD_STATE.of();
        }
        return unpaid;
    }

    /** 待付 = amount - paid_amount (null 兜底 0; 读侧/批量整额登记共用) */
    public static BigDecimal unpaidOf(SettleBillEntity bill) {
        return OaTexts.nvl(bill.getAmount()).subtract(OaTexts.nvl(bill.getPaidAmount()));
    }
}