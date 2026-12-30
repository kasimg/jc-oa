package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地内部结算明细行实体（V459 base_internal_settlement_line）。
 */
@Getter
@Setter
@TableName(value = "base_internal_settlement_line", autoResultMap = true)
public class BaseInternalSettlementLineEntity extends BaseEntity {

    private Long settlementId;
    private Long projectId;
    private Long baseId;
    private String attributionMonth;
    private Long pricingDetailId;
    private String stage;
    private String dataType;
    private String unit;
    private String queue;
    private BigDecimal refDailyQty;
    private BigDecimal approvedQty;
    private BigDecimal unitPrice;
    private Integer coef;
    private BigDecimal bonus;
    private BigDecimal rawAmount;
    private BigDecimal lineAmount;
    private String ruleVersion;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String calcBasis;

    private String remark;
}
