package com.jc.oa.supplier.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 供应商收款账户 (V9 sup_bank_account + V31 is_default)。
 * uk_sup_bank_account 每供应商仅一条生效行 (BR-SUP-18) —— 与前端 accounts[] 多条形状冲突,
 * 本域口径: **首条**入本表, 余条进 sys_field_data 载体 extraAccounts (契约 §5-B/实现报告)。
 * account_no_enc 列名沿 V9 (AES/GCM 加密基建未建), 现照抄前端脱敏串直存 (如 4402****9981)。
 */
@Getter
@Setter
@TableName("sup_bank_account")
public class SupBankAccountEntity extends BaseEntity {

    private Long supplierId;

    /** 收款银行 → 前端 bank */
    private String bankName;

    /** 银行行号 → 前端 bankNo */
    private String branchNo;

    /** 收款人账号 → 前端 acct (脱敏串直存, 密文基建回 S 线) */
    private String accountNoEnc;

    /** 开户名 → 前端 holder */
    private String accountName;

    /** 默认收款账户 (V31) → 前端 def */
    private Boolean isDefault;
}
