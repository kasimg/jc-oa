package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地内部结算操作留痕实体（V459 base_internal_settlement_log；append-only 禁删改）。
 */
@Getter
@Setter
@TableName(value = "base_internal_settlement_log", autoResultMap = true)
public class BaseInternalSettlementLogEntity extends AppendOnlyEntity {

    private Long settlementId;
    private Long lineId;
    private String action;
    private String reason;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String beforeSnapshot;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String afterSnapshot;

    private BigDecimal headerTotalBefore;
    private BigDecimal headerTotalAfter;
    private Long operatorId;
    private String operatorName;

    public void stamp(LocalDateTime now) {
        setCreatedAt(now);
    }
}
