package com.jc.oa.inquiry.entity;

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
 * 询报价记录 (V383 inquiry_quote): 立项前可独立存在, 成交后关联项目.
 * 结构化计价条件 conditions JSONB [{name,value}], 凭证附件 attachments JSONB
 * [{id,name,size,type,path}] (本体 FileStore biz=inquiry). 状态 0 跟进中/1 已成交/2 未成交.
 */
@Getter
@Setter
@TableName(value = "inquiry_quote", autoResultMap = true)
public class InquiryQuoteEntity extends BaseEntity {

    /** 客户档案 id (可空 = 潜在客户, 此时 customerName 为手填名称) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long customerId;

    /** 客户名称快照 / 潜在客户名称 */
    private String customerName;

    /** 业务时间 */
    private LocalDate bizDate;

    /** 环节 */
    private String stage;

    /** 数据类型 */
    private String dataType;

    /** 计价单位 */
    private String unit;

    /** 队列 */
    private String queue;

    /** 报价单价 (NUMERIC(20,8)) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal quotePrice;

    /** 报价金额 (NUMERIC(16,2)) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal quoteAmount;

    /** 高频结构化计价条件 [{name,value}] */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String conditions;

    /** 原始计价备注 */
    private String rawNote;

    /** 凭证附件元数据 [{id,name,size,type,path}] */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String attachments;

    /** 未成交原因 (可选, 状态 2 时保留) */
    private String lostReason;

    /** 状态 0 跟进中 1 已成交 2 未成交 */
    private Integer status;

    /** 关联项目 id (已成交后写入) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long projectId;

    /** 价格来源 (ADR 0008 留档, 缺省「询报价记录」) */
    private String source;

    /** 记录版本 (每次有效修改/状态流转递增, 供留痕与历史台账引用) */
    private Integer version;
}
