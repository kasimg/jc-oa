package com.jc.oa.fin.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 银行流水解析规则 (V19 bank_parse_rule, BR-FLOW-1「一行一银行、只管文件怎么读」)。
 *
 * <p>E4 写侧实体: 只声明 /bank 页规则表单能填的列 + V19 里 NOT NULL 且无默认值的列。
 * 表单没有「日期列/对方户名列/备注匹配列」这些文件映射输入 (原站有、本仓克隆裁到 6 键),
 * 而 {@code bank}/{@code payer}/{@code date_col}/{@code payee_col}/{@code match_cols} 五列 NOT NULL
 * —— 前两列从 bank_account 带出, 后三列按 {@code BankWriteService} 的常量落占位
 * (补这些输入要新 migration 之外的工作量, 属 S 线; 禁新增 migration 是 E 线硬规则)。</p>
 */
@Getter
@Setter
@TableName(value = "bank_parse_rule", autoResultMap = true)
public class BankParseRuleEntity extends BaseEntity {

    /** 规则名称 (如 镇江-工商银行) → 前端 name */
    private String name;

    /** 银行名 (bank_account.bank 带出, 表单不填) */
    private String bank;

    /** 公司主体 (bank_account.payer 带出, 表单不填) */
    private String payer;

    /** 对公账户简称 → 前端 account (须存在于 bank_account) */
    private String acctShort;

    /** csv / xls / xlsx → 前端 format */
    private String fmt;

    /** 表头行数 → 前端 headerRows */
    private Integer skipRows;

    /** 日期列名 (表单无输入, 落 DEFAULT_DATE_COL) */
    private String dateCol;

    /** 对方户名列名 (表单无输入, 落 DEFAULT_PAYEE_COL) */
    private String payeeCol;

    /** 备注匹配列 JSONB 数组 (表单无输入, 落 DEFAULT_MATCH_COLS) */
    @TableField(value = "match_cols", typeHandler = JsonbTypeHandler.class)
    private String matchCols;

    /** 启用 → 前端 enabled (停用不参与导入取规则) */
    private Boolean enabled;
}
