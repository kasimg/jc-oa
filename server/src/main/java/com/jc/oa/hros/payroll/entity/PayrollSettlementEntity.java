package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 离职结算单 (V151 hros_sal_settlement; 员工唯一 uk)。结算日写侧闸 ≥入职日 (SAL-1065);
 * 离职日期登记手填〔自研定案〕, 刀10 离职单通过时联动回写; 应结总额人工核定。
 */
@Getter
@Setter
@TableName("hros_sal_settlement")
public class PayrollSettlementEntity extends BaseEntity {

    /** 薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬) */
    private Integer zone;

    /** 所属基地 ID (V463: zone=2 必填, zone=0/1 恒空) */
    private Long baseId;

    /** 员工 (员工唯一) */
    private Long employeeId;

    /** 薪资结算日 */
    private LocalDate settlementDate;

    /** 离职日期 (可空 = 预登记) */
    private LocalDate leaveDate;

    /** 应结总额 (人工核定) */
    private BigDecimal totalAmount;

    /** 备注 */
    private String remark;
}
