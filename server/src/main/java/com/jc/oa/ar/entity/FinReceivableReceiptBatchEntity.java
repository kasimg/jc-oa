package com.jc.oa.ar.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户回款批量确认批次 (V358 fin_receivable_receipt_batch, append-only)。
 * 同一客户一次转账付清多张跨项目应收单时记录转账总额与共享实际到账日;
 * 回款归集只按明细 fin_receivable_receipt 逐单统计, 批次转账总额不二次计入。
 */
@Getter
@Setter
@TableName("fin_receivable_receipt_batch")
public class FinReceivableReceiptBatchEntity extends AppendOnlyEntity {

    /** 客户 (cus_customer.id; 批次内各应收单同属该客户) */
    private Long customerId;

    /** 客户名快照 */
    private String customerName;

    /** 实际到账日 (批次内各单共用) */
    private LocalDate receivedOn;

    /** 本笔转账金额 (须等于选中各应收单合计) */
    private BigDecimal transferAmount;

    /** 本次批量确认的应收单/回款行数 */
    private Integer receiptCount;

    /** 确认操作人显示名 */
    private String operatorName;
}
