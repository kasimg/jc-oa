package com.jc.oa.customer.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户开票信息 (V8 cus_customer_invoice, 1:N + V11 tax_no)。
 * BR-CUS-3: 同页整单维护 —— 保存走「逻辑删旧行 + 重插非空行」(契约 §5-B)。
 * 无 is_default 列: 抓包与本仓前端一致按「数组首条 = 默认抬头」, 故读映射 ORDER BY id ASC 即可。
 */
@Getter
@Setter
@TableName("cus_customer_invoice")
public class CusCustomerInvoiceEntity extends BaseEntity {

    /** 所属客户 */
    private Long customerId;

    /** 发票抬头 (与营业执照一致) */
    private String title;

    /** 开票地址 → 前端 addr */
    private String address;

    /** 开票电话 → 前端 tel */
    private String phone;

    /** 开户行 → 前端 bank */
    private String bankName;

    /** 银行账号 → 前端 acct */
    private String bankAccount;

    /** 邮寄地址 → 前端 mail */
    private String mailAddress;

    /** 纳税人识别号 → 前端 taxNo */
    private String taxNo;
}
