package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.longOr;
import static com.jc.oa.common.base.OaTexts.trim;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.mapper.SettleBillPaymentMapper;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 付款红冲校验 (/bill-pay-reverse): 状态闸 {待付款, 支付中, 支付失败} → STL-0002;
 * 被冲行须属本单、是原始登记行、未被冲过 → STL-0002; 原因必填 → STL-0049。
 */
@Component
@RequiredArgsConstructor
public class SettlePayReverseValidator {

    private static final Set<Integer> REVERSIBLE = Set.of(
            SettleConstants.BILL_STATUS_UNPAID,
            SettleConstants.BILL_STATUS_PAYING,
            SettleConstants.BILL_STATUS_PAY_FAILED);

    private final SettleBillPaymentMapper paymentMapper;

    public void checkState(SettleBillEntity bill) {
        if (!REVERSIBLE.contains(bill.getStatus())) {
            throw SettleErrorCode.BAD_STATE.of();
        }
    }

    public SettleBillPaymentEntity requireOriginal(SettleBillEntity bill, String paymentId) {
        SettleBillPaymentEntity row = find(bill, paymentId);
        if (row == null || row.getReversedPaymentId() != null) {
            throw SettleErrorCode.BAD_STATE.of();
        }
        Long already = paymentMapper.selectCount(Wrappers.<SettleBillPaymentEntity>lambdaQuery()
                .eq(SettleBillPaymentEntity::getReversedPaymentId, row.getId()));
        if (already != null && already > 0) {
            throw SettleErrorCode.BAD_STATE.of();
        }
        return row;
    }

    public String requireNote(String raw) {
        String note = trim(raw);
        if (note.isEmpty()) {
            throw SettleErrorCode.REVERSE_NOTE_REQUIRED.of();
        }
        return note;
    }

    private SettleBillPaymentEntity find(SettleBillEntity bill, String paymentId) {
        if (!hasText(paymentId)) {
            return null;
        }
        Long id = longOr(trim(paymentId), null);
        if (id == null) {
            return null;
        }
        SettleBillPaymentEntity row = paymentMapper.selectById(id);
        return row != null && bill.getId().equals(row.getBillId()) ? row : null;
    }
}
