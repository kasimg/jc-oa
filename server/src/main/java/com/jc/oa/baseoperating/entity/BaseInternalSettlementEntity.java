package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地内部结算月单主表实体（V459 base_internal_settlement）：
 * 按「项目 × 基地 × 自然月」唯一（首行保存自动创建、末行软删保留主表与历史）。
 */
@Getter
@Setter
@TableName("base_internal_settlement")
public class BaseInternalSettlementEntity extends BaseEntity {

    private Long projectId;
    private String projectCode;
    private String projectName;
    private Long baseId;
    private String baseName;
    private String attributionMonth;
    private Integer activeLineCount;
    private BigDecimal amountTotal;
    private Integer version;
}
