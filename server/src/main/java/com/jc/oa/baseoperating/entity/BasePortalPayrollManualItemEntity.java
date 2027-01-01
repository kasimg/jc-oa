package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;
import lombok.EqualsAndHashCode;

/**
 * 基地门户初期手动基本工资记录实体（V494）。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = true)
@TableName("base_portal_payroll_manual_item")
public class BasePortalPayrollManualItemEntity extends BaseEntity {

    private Integer zone;
    private Long baseId;
    private String ym;
    private Long userId;
    private BigDecimal baseSalary;
    private String reason;
    private Long operatorId;
}
