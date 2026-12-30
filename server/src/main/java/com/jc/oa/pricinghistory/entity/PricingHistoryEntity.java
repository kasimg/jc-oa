package com.jc.oa.pricinghistory.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 历史计价台账 (V386 pricing_history): 客户侧/执行侧报价、参考价、结算与调价留痕.
 * 每行是业务发生时的历史事实快照 (只追加); dedup_key 幂等判重; snapshot/calc_basis/missing JSONB 留原值.
 */
@Getter
@Setter
@TableName(value = "pricing_history", autoResultMap = true)
public class PricingHistoryEntity extends BaseEntity {

    /** customer 客户侧 / execution 执行侧 */
    private String side;

    /** 记录类型 (inquiry_quote/customer_pricing/...) */
    private String entryKind;

    /** 业务时间 (报价日/结算日/配置维护日) */
    private LocalDate bizDate;

    /** 归属月 YYYY-MM (客户结算/结算申请) */
    private String period;

    /** 适用期间起 (供应商时段参考价/结算期) */
    private LocalDate applicableFrom;

    /** 适用期间止 */
    private LocalDate applicableTo;

    /** 交易方 (客户侧=客户, 执行侧=供应商) */
    private Long counterpartyId;
    private String counterpartyName;

    /** 项目客户快照 (两侧都保留, 便于按客户检索) */
    private Long customerId;
    private String customerName;

    /** 供应商快照 (执行侧) */
    private Long supplierId;
    private String supplierName;

    /** 基地快照 (执行侧基地参考价/调价) */
    private Long baseId;
    private String baseName;

    /** 项目及归属快照 */
    private Long projectId;
    private String projectCode;
    private String projectName;
    private String industry;
    private String owner;
    private String pm;

    /** 环节/数据类型/计价单位/队列/结构化条件/原始备注 */
    private String stage;
    private String dataType;
    private String unit;
    private String queue;
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String conditions;
    private String rawNote;

    /** 来源单据与行引用 (追溯到原始询报价/项目计价/结算单据) */
    private String sourceDocKind;
    private Long sourceDocId;
    private String sourceDocCode;
    private String sourceLineRef;
    private Integer sourceVersion;

    /** 归属引用 */
    private Long customerPricingId;
    private Long executionDetailId;

    /** 客户侧单价/金额/预估量 (承接单价/客户结算单价/报价单价; 对执行侧角色隐藏) */
    private BigDecimal arPrice;
    private BigDecimal customerAmount;
    private BigDecimal estQty;

    /** 执行侧参考价/执行结算单价/数量/人工覆盖/系数/奖惩/最终金额 */
    private BigDecimal qty;
    private BigDecimal execRefPrice;
    private BigDecimal execSettlePrice;
    private String priceBasis;
    private Boolean manualOverride;
    private Integer coef;
    private BigDecimal bonus;
    private BigDecimal finalAmount;

    /** 调价留痕: 字段名/前值/后值/生效时间/操作人/原因 */
    private String priceField;
    private BigDecimal priceBefore;
    private BigDecimal priceAfter;
    private LocalDateTime effectiveAt;
    private String operatorName;
    private String changeReason;

    /** 计算依据 JSONB / 来源完整快照 JSONB / 缺失标记数组 JSONB */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String calcBasis;
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String snapshot;
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String missing;

    /** 分层精确判重键 (唯一索引) */
    private String dedupKey;
}
