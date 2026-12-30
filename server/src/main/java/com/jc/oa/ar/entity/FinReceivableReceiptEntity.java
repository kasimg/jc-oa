package com.jc.oa.ar.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户回款到账记录 (V358 fin_receivable_receipt, append-only)。
 * 本期一张应收单一次全额确认一行; 独立成表保留以后支持同一应收单多笔到账的扩展空间。
 * 按实际到账日 received_on 所在自然月与应收单项目 project_id 快照归集。
 */
@Getter
@Setter
@TableName("fin_receivable_receipt")
public class FinReceivableReceiptEntity extends AppendOnlyEntity {

    /** 应收单 (fin_receivable.id) */
    private Long receivableId;

    /** 应收单号快照 (AR-yymm-NN) */
    private String receivableCode;

    /** 客户快照 (cus_customer.id) */
    private Long customerId;

    /** 项目归属快照 (沿用应收单项目; 可空) */
    private Long projectId;

    /** 实际到账金额 (本期=应收单全额) */
    private BigDecimal amount;

    /** 实际到账日 */
    private LocalDate receivedOn;

    /** 批量确认批次 (fin_receivable_receipt_batch.id; 单笔为空) */
    private Long batchId;

    /** SINGLE 单笔确认 / BATCH 批量确认 */
    private String source;

    /** 确认操作人显示名 */
    private String operatorName;
}
