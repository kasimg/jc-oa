package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 月度计薪单 (V118 hros_sal_monthly + V120 引擎列; 员工×年×月, uk 兜底)。
 * 状态机 (PayrollMonthlyStatusEnum): 1 待计算 → 2 已计算 → 3 已确认锁定, 非法迁移 SAL-104x。
 * item_values = 生成时刻按组绑定模板 item_ids 展开的列值快照
 * ([{itemId,itemName,valueKind,amount}], 形状单源 PayrollCalcSupport.Column) ——
 * 后续改模板/改项目名不影响已生成单 (快照口径, 决策基线1)。
 * group_id/template_id 为计薪时点快照列 (V118 预留, 本刀写入); 合计三列计算时写入。
 */
@Getter
@Setter
@TableName(value = "hros_sal_monthly", autoResultMap = true)
public class PayrollMonthlyEntity extends BaseEntity {

    /** 薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬) */
    private Integer zone;

    /** 所属基地 ID (V463: zone=2 必填, zone=0/1 恒空) */
    private Long baseId;

    /** 员工 (hros_employee 逻辑外键) */
    private Long employeeId;

    /** 计薪年 (1970~2100 DB CHECK 双钉) */
    private Integer statYear;

    /** 计薪月 (1~12) */
    private Integer statMonth;

    /** 计薪时所属薪资组快照 */
    private Long groupId;

    /** 计薪所用模板快照 */
    private Long templateId;

    /** 单据状态 (PayrollMonthlyStatusEnum) */
    private Integer status;

    /** 列值快照 JSONB (生成时展开, 引擎按 valueKind 重算覆写派生列) */
    @TableField(value = "item_values", typeHandler = JsonbTypeHandler.class)
    private String itemValues;

    /** 当月应税所得快照 (计算时写入, 个税年度累计加数单源) */
    private BigDecimal taxableAmount;

    /** 应发合计 (Σ类别1应发 − Σ类别2应发扣项) */
    private BigDecimal grossAmount;

    /** 个税代扣 (自研极简累计预扣当月应扣) */
    private BigDecimal taxAmount;

    /** 实发合计 (应发 − 参与实发的扣项〔含个税〕) */
    private BigDecimal netAmount;
}
