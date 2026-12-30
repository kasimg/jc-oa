package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 结算单付款登记台账 (V319 settle_bill_payment, append-only; 前端 payments[])。
 * 一单多笔: 财务登记「付款日期 + 金额」, 已付合计在 settle_bill.paid_amount (同事务累加);
 * 本刀无冲正/改删入口 —— 登错走支付失败/重新发起或另立刀。
 */
@Getter
@Setter
@TableName("settle_bill_payment")
public class SettleBillPaymentEntity extends AppendOnlyEntity {

    /** 结算单 (settle_bill.id) */
    private Long billId;

    /** 付款日期 (业务日, 财务填; 允许补录) → 前端 payments[].date */
    private LocalDate payDate;

    /** 本笔付款金额 (>0, ≤登记时待付; 服务端 STL-0040 闸) → 前端 payments[].amount */
    private BigDecimal amount;

    /** 备注 (可选) → 前端 payments[].note */
    private String note;

    /** 操作人显示名快照 → 前端 payments[].who */
    private String operatorName;

    /** 被冲的原始登记行 id (V345; NULL=原始登记行, 非空=红冲行) */
    private Long reversedPaymentId;
}