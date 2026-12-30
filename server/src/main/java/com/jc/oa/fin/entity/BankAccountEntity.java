package com.jc.oa.fin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 对公账户 (V19 bank_account + V31 fmt/rule_id 加列; 只读)。
 * 前端 bankAccounts 行照 BankAccount 接口: id='BA-'+%02d, name=short_name,
 * entity=payer, bank=bank, balance=balance; rule/monthIn/monthOut 无列,
 * 走 sys_field_data 载体 (biz_object='bank_account', 契约 §1)。
 */
@Getter
@Setter
@TableName("bank_account")
public class BankAccountEntity extends BaseEntity {

    /** 公司主体 → 前端 entity */
    private String payer;

    private String bank;

    /** 账户简称 (uk 唯一; finanalysis 现金信息消费键) → 前端 name */
    private String shortName;

    /** 余额快照 → 前端 balance */
    private BigDecimal balance;

    /** 对账单格式标识 (V31 抓包列; 银行域真实现用, 本域读侧不输出) */
    private String fmt;

    /** 默认解析规则 (V31; 留空给银行域, 本域 rule 走载体) */
    private Long ruleId;
}
