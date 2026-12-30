package com.jc.oa.ar.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 发票 (V16 fin_invoice + V357 OCR 校正/结算关联字段; 销项+进项同表 direction 区分)。
 * 金额禁 double (ArchUnit §2.6-6); tax_rate 存小数 (0.06), 前端 `6%` 字面量由
 * ArMapping.taxText / taxRateValue 互转。V357 起 amount_excl/tax_amount 为人工确认列
 * (不再 DB 生成), 与价税合计三者应用侧校验一致; seller_name/seller_tax_id 为我方开票主体,
 * 独立于供应商打款主体 (settle_payer)。
 */
@Getter
@Setter
@TableName("fin_invoice")
public class FinInvoiceEntity extends BaseEntity {

    /** 发票号码 (前端 no 直出; `25********NN` 照抓包, 红冲负数行同号体系) */
    private String invoiceNo;

    /** 方向: 1 销项 2 进项 → 前端 dir */
    private Integer direction;

    /** 票种: 专票/普票 → 前端 type 直出 */
    private String invoiceType;

    /** 开票日期 → 前端 date yyyy-MM-dd */
    private LocalDate issuedOn;

    /** 价税合计 (含税, 红冲为负) → 前端 amount (BigDecimal 内部承载, Map 组装出 number) */
    private BigDecimal amountIncl;

    /** 税率小数 (0.06; CHECK < 1) → 前端 tax `6%` 字面量 */
    private BigDecimal taxRate;

    /** 抵扣: 1 全额抵扣 2 不抵扣 3 待认证 → 前端 deduct */
    private Integer deductType;

    /** 收款态: 0 未收款 1 已收款 2 红冲 → 前端 pay */
    private Integer payState;

    /** 销项: 客户 (cus_customer, 可空悬空) → 前端 customer = String.valueOf(id) */
    private Long customerId;

    /** 项目 (prj_project, 可空) → 前端 proj = code 反查 */
    private Long projectId;

    /** 进项: 销方供应商 (sup_supplier, 可空) → 前端 customer = `S-` + %04d */
    private Long supplierId;

    /** 备注 (契约 §1 不输出) */
    private String remark;

    /** 票面购方名称 (OCR 识别后可人工校正; V357) */
    private String buyerName;

    /** 票面购方税号 (V357) */
    private String buyerTaxId;

    /** 票面销售方名称 (我方开票主体, 独立于供应商打款主体; V357) */
    private String sellerName;

    /** 票面销售方税号 (V357) */
    private String sellerTaxId;

    /** 不含税金额 (人工确认列; V357 起非生成列) */
    private BigDecimal amountExcl;

    /** 税额 (人工确认列; V357 起非生成列) */
    private BigDecimal taxAmount;

    /** 单据版本 (保存后更正递增; V357) */
    private Integer version;
}
