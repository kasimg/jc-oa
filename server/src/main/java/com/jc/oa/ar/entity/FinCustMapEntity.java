package com.jc.oa.ar.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户名称映射 (V17 fin_cust_map; 发票 PDF 购方工商全称 → 客户主档, uk pdf_name)。
 * 前端 custMap 行 {pdf, cust}: pdf=pdf_name 直出, cust=customer_id → String.valueOf (D-cust id 口径)。
 * customer_name 快照 (汇总简称优先) 读侧不输出, 汇总名由前端取主档 short 现算。
 */
@Getter
@Setter
@TableName("fin_cust_map")
public class FinCustMapEntity extends BaseEntity {

    /** 发票 PDF 购方工商全称 (uk 唯一) → 前端 pdf */
    private String pdfName;

    /** 客户 (cus_customer, NOT NULL) → 前端 cust = String.valueOf(id) */
    private Long customerId;

    /** 客户名快照 (简称优先, 汇总名; 读侧不输出) */
    private String customerName;

    /** 备注 (前端映射弹窗无此键, 读侧不输出) */
    private String remark;
}
