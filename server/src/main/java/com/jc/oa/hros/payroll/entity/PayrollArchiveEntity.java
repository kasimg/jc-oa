package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 员工薪资档案版本 (V151 hros_sal_archive; 员工×生效日一版, uk 兜底)。
 * item_values JSONB 形状单源 {@link com.jc.oa.hros.payroll.service.support.PayrollCalcSupport
 * #readArchiveItems} ([{itemId, amount}] 固定月额); 刀5 月度单生成按「计薪期间内生效的最新版本」取数。
 * 版本只增不改 (调薪 = 落新版, 删 = 逻辑删; 原站调薪任务态机不做〔自研定案, 缺口3〕)。
 */
@Getter
@Setter
@TableName(value = "hros_sal_archive", autoResultMap = true)
public class PayrollArchiveEntity extends BaseEntity {

    /** 薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬) */
    private Integer zone;

    /** 所属基地 ID (V463: zone=2 必填, zone=0/1 恒空) */
    private Long baseId;

    /** 员工 (hros_employee 逻辑外键) */
    private Long employeeId;

    /** 生效日 (同员工唯一) */
    private LocalDate enableDate;

    /** 定薪时点所属薪资组模板快照 (可空 = 未挂组) */
    private Long templateId;

    /** 固定月额明细 JSONB ([{itemId, amount}]) */
    @TableField(value = "item_values", typeHandler = JsonbTypeHandler.class)
    private String itemValues;

    /** 来源 (1 定薪 / 2 调薪, PayrollArchiveSourceEnum) */
    private Integer source;

    /** 定薪/调薪原因 */
    private String reason;

    /** 备注 */
    private String remark;
}
