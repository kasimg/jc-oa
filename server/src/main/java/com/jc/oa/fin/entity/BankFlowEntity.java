package com.jc.oa.fin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 银行流水事实表 (V19 bank_flow + V31 trade_time/detail 加列; 只读)。
 * 前端 bankFlows 行照 BankFlow 接口: id='BF-'+%03d, dir=direction 中文,
 * detailNode=node_id→exp_node.code, source=载体, state/writeOffTo/proj=live 核销关系现算。
 */
@Getter
@Setter
@TableName("bank_flow")
public class BankFlowEntity extends BaseEntity {

    /** 对公账户 (bank_account) → 前端 account = short_name 反查 */
    private Long bankAccountId;

    /** 导入批次 (本域存量流水无批次, 读侧不输出) */
    private Long batchId;

    /** 交易日期 → 前端 date */
    private LocalDate tradeDate;

    /** 1 支出 2 收入 → 前端 dir */
    private Integer direction;

    private BigDecimal amount;

    /** 摘要原文 → 前端 summary */
    private String summary;

    /** 对方户名 → 前端 payer */
    private String counterparty;

    /** 对方账号 (读侧不输出) */
    private String oppAcct;

    /** 流水号 (读侧不输出) */
    private String serialNo;

    /** 费用所属月 CHAR(7) (读侧不输出) */
    private String belongMonth;

    /** 0 否 1 互转 2 退款 3 贷款本金 (起读侧 state 用它出「已剔除」) */
    private Integer excluded;

    /** 分类 exp_node (单据带出/补认才有) → 前端 detailNode */
    private Long nodeId;

    /** 0 无 1 无单据补认 2 系统拆分 3 工资校正 4 财务指定 (信息列; 前端 source 走载体) */
    private Integer src;

    /** 人工校正过 → 前端 corrected (仅 true 出键) */
    private Boolean corrected;
}
