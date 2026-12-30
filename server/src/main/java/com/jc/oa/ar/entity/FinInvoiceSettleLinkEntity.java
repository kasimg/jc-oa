package com.jc.oa.ar.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 销项发票↔客户结算期关联 (V357 fin_invoice_settle_link)。
 * 每笔客户结算期至多关联一张有效发票 (部分唯一索引兜底并发抢占); link_amount 记录关联时
 * 该笔结算期的全部含税金额, 保留以便以后支持拆票; 补关联不改变开票月与回款月。
 */
@Getter
@Setter
@TableName("fin_invoice_settle_link")
public class FinInvoiceSettleLinkEntity extends BaseEntity {

    /** 销项发票 (fin_invoice.id, direction=1) */
    private Long invoiceId;

    /** 客户结算期 (settle_customer.id) */
    private Long settleCustomerId;

    /** 关联时自动记录的全部含税金额 */
    private BigDecimal linkAmount;
}
