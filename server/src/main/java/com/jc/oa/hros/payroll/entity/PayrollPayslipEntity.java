package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 发放批行 (V155 hros_sal_payslip 启用; V118 壳 + batch_id/快照列)。
 * 列值快照形状单源 {@link com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column}。
 */
@Getter
@Setter
@TableName(value = "hros_sal_payslip", autoResultMap = true)
public class PayrollPayslipEntity extends BaseEntity {

    /** 薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬) */
    private Integer zone;

    /** 所属基地 ID (V463: zone=2 必填, zone=0/1 恒空) */
    private Long baseId;

    /** 员工 (hros_employee 逻辑外键) */
    private Long employeeId;

    /** 发放年 */
    private Integer statYear;

    /** 发放月 */
    private Integer statMonth;

    /** 实发合计 (月度单快照) */
    private BigDecimal netPay;

    /** 个税代扣 (月度单快照) */
    private BigDecimal taxAmount;

    /** 状态 (V118 壳列; 批级状态在 batch, 行级保留 1 口径) */
    private Integer status;

    /** 所属发放批 */
    private Long batchId;

    /** 来源薪资组快照 */
    private Long groupId;

    /** 来源模板快照 */
    private Long templateId;

    /** 应发合计 (月度单快照) */
    private BigDecimal grossAmount;

    /** 列值快照 JSONB ([{itemId,itemName,valueKind,amount}]) */
    @TableField(value = "item_values", typeHandler = JsonbTypeHandler.class)
    private String itemValues;

    /** 收款银行快照 (V467: zone=2 建批固化) */
    private String bankName;

    /** 收款卡号快照 (V467: zone=2 建批固化) */
    private String wageCardNo;
}
