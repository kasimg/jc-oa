package com.jc.oa.ar.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 发票留痕 (V17 fin_invoice_log, append-only; BR-AR-2, 开票写 CREATE 痕)。
 * 红冲/调整 (REVERSAL/ADJUST) 原站无入口 (契约 §5-C3), 本域只写 CREATE; bootstrap 不输出。
 */
@Getter
@Setter
@TableName("fin_invoice_log")
public class FinInvoiceLogEntity extends AppendOnlyEntity {

    /** 发票 id (fin_invoice.id) */
    private Long invoiceId;

    /** 动作: CREATE/REVERSAL/ADJUST */
    private String action;

    /** 留痕详情 (开票: 销项专票 412000 · 项目 PRJ-D105) */
    private String detail;

    /** 操作人显示名快照 */
    private String operatorName;
}
