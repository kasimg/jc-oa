package com.jc.oa.customer.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户合同 (V21 cus_contract + V31 files/project_ids)。
 * 状态由日期推算、不落库 (V21 定案), 抓包行内亦无 state 键 → 读映射不产出状态 (契约 §1)。
 *
 * <p>四个日期列标 {@code FieldStrategy.ALWAYS}: 本表唯一写方 ContractWriteService 是「整单覆盖」
 * (表单把 16 列全量回传), 而 MP 默认 NOT_NULL 会把 null 日期踢出 SET 子句 —— 不标 ALWAYS 则
 * 「签约日清空退回草稿」「履约起止日清掉」这类编辑静默失效。本表没有只 set 个别列的补丁更新,
 * 故 ALWAYS 不会误刷别列 (客户域同类问题靠落 "" 解决, 见 CustomerWriteService#apply)。</p>
 */
@Getter
@Setter
@TableName(value = "cus_contract", autoResultMap = true)
public class CusContractEntity extends BaseEntity {

    /** 合同编号 (uk) */
    private String no;

    private String name;

    /** 客户 → 前端 customer (抓包恒空串, 本仓如实落真实 id) */
    private Long customerId;

    /** 框架协议 / 单项合同 / 补充协议 */
    private String kind;

    /** 金额 (BigDecimal → 全局约定序列化为字符串) */
    private BigDecimal amount;

    /** 税率 (%) */
    private BigDecimal taxRate;

    /** 签署日 (空 = 草稿态) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate signedOn;

    /** 有效期起 → 前端 from */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate fromDate;

    /** 有效期止 → 前端 to */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate toDate;

    /** 商务负责人 */
    private String owner;

    /** 收款节点 JSONB 原文 [{k,name,pct,amount,dueOn,cond}] */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String terms;

    /** 终止日 (唯一存储的状态) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate endedOn;

    /** 终止原因 */
    private String endedWhy;

    private String note;

    /** 合同附件 JSONB 原文 [{id,name,size,type}] (V31) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String files;

    /** 关联项目 id JSONB 原文 (V31) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String projectIds;
}
