package com.jc.oa.fin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 公司账户 (V18 co_account, 接管) —— /coacct 页「对方账号」口径单源:
 * 哪个账号是自己人 (互转不算支出)、哪个是某银行的贷款还款户 (命中即判贷款流水)。
 * 消费方 = 读键 coAccounts (bootstrap), 写端点 /api/coacct/save|remove。
 *
 * <p>与 bank_account 是两张表: 那张是「我方账户余额」(短名/余额), 本张是「对方账号」判据,
 * 同键只有 bank 一项, 不可合并 (前端 coaccts.ts 头注同款口径)。</p>
 *
 * <p>继承 {@link BaseEntity} = 软删 (主数据禁物理 DELETE); 注意 uk_co_account_no 是全表唯一,
 * 软删行仍占号 —— 删后重录同账号由应用层查重 (live 行) 放行、insert 撞唯一时折 COA-0004 同句
 * 人话, 不许裸 500 (uk_exp_node_sibling 同款坑的正确修法); 放开需部分唯一索引, 属 DDL 批准制。</p>
 */
@Getter
@Setter
@TableName("co_account")
public class CoAccountEntity extends BaseEntity {

    /** 公司主体 (V18 VARCHAR(32); 值域吃 DICT payer, 镇江嘉创/毕节嘉创/马鞍山) */
    private String payer;

    /** 开户银行 (DICT bankList) */
    private String bank;

    /** 银行账号 —— 原样存 (带空格), 归一化 (去空格横线) 只发生在比对时 */
    private String acctNo;

    /** 账户类型 (V18 ck_co_account_kind: 1 普通账户 2 还款账户) */
    private Integer kind;
}
