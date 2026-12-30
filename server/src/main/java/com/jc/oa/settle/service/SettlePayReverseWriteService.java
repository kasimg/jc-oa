package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.nvl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleBillPayReverseRequest;
import com.jc.oa.settle.dto.SettleBillView;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.enums.SettleBillLogActionEnum;
import com.jc.oa.settle.factory.SettleFactory;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.mapper.SettleBillPaymentMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 红冲付款登记 (/bill-pay-reverse, ADR 0003): 追加一笔等额负数行, 原登记行不动,
 * 已付合计同事务回减。闸序: 单存在 (行锁) → 状态属待付款/支付中/支付失败 (STL-0002) →
 * 该行属本单、是原始登记行、未被冲过 (STL-0002) → 原因必填 (STL-0049)。
 * 每笔登记至多冲一次由库层唯一部分索引兜底; 支付失败态保持支付失败, 其余状态归零回待付款、否则支付中。
 */
@Service
@RequiredArgsConstructor
public class SettlePayReverseWriteService {

    private final SettleBillService billService;
    private final SettleBillMapper billMapper;
    private final SettleBillPaymentMapper paymentMapper;
    private final SettleBillLogWriter logs;
    private final SettleQueryService queryService;
    private final SettlePayReverseValidator reverseValidator;
    private final SettleFactory factory;
    private final SettleTrailWriter trailWriter;

    @Transactional
    public SettleBillView reverse(SettleBillPayReverseRequest req) {
        SettleBillEntity bill = billService.requireBill(req.id());
        reverseValidator.checkState(bill);
        SettleBillPaymentEntity original = reverseValidator.requireOriginal(bill, req.paymentId());
        String note = reverseValidator.requireNote(req.note());
        SettleBillPaymentEntity reversal = factory.payment(bill.getId(), OaTime.today(),
                original.getAmount().negate(), note, original.getId());
        paymentMapper.insert(reversal);
        BigDecimal before = nvl(bill.getPaidAmount());
        BigDecimal paid = before.subtract(original.getAmount());
        Integer oldStatus = bill.getStatus();
        int status = Integer.valueOf(SettleConstants.BILL_STATUS_PAY_FAILED).equals(oldStatus)
                ? SettleConstants.BILL_STATUS_PAY_FAILED
                : (paid.signum() == 0 ? SettleConstants.BILL_STATUS_UNPAID : SettleConstants.BILL_STATUS_PAYING);
        billMapper.update(null, new LambdaUpdateWrapper<SettleBillEntity>()
                .eq(SettleBillEntity::getId, bill.getId())
                .set(SettleBillEntity::getPaidAmount, paid)
                .set(SettleBillEntity::getStatus, status)
                .set(SettleBillEntity::getUpdatedAt, OaTime.now()));
        logs.add(bill.getId(), SettleBillLogActionEnum.PAY_REVERSE, SettleSession.currentName(),
                String.format(SettleConstants.FMT_PAY_REVERSE_TO,
                        SettleMapping.money(original.getAmount()), original.getPayDate(), note));
        recordTrail(bill, reversal, before, paid, oldStatus, status, note);
        return queryService.billRowOf(bill.getId());
    }

    private void recordTrail(SettleBillEntity bill, SettleBillPaymentEntity reversal, BigDecimal before,
            BigDecimal paid, Integer oldStatus, int status, String note) {
        trailWriter.billStatus(bill, oldStatus, status, "PAY_REVERSE", note, OaTime.today());
        trailWriter.billChanges(bill, List.of(TrailFieldChangeInput.of("paidAmount", "已付金额",
                SettleMapping.moneyOut(before), SettleMapping.moneyOut(paid))),
                "PAY_REVERSE", note, OaTime.today());
        trailWriter.paymentStatus(bill, reversal, "已登记", "已红冲", "PAY_REVERSE", note,
                OaTime.today());
    }
}
