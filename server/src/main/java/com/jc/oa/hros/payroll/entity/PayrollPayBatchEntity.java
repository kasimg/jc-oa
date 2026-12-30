package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 发放批次 (V155 hros_sal_pay_batch; V118 预留发放单域启用)。
 * 批行在 hros_sal_payslip (batch_id); 批行是月度单快照不回写 (原站「发放表不会影响工资表」语义)。
 */
@Getter
@Setter
@TableName("hros_sal_pay_batch")
public class PayrollPayBatchEntity extends BaseEntity {

    /** 薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬) */
    private Integer zone;

    /** 所属基地 ID (V463: zone=2 必填, zone=0/1 恒空) */
    private Long baseId;

    /** 批名 (未删行内唯一) */
    private String name;

    /** 发放年 */
    private Integer statYear;

    /** 发放月 */
    private Integer statMonth;

    /** 发放模板快照 */
    private Long templateId;

    /** 状态 (PayrollPayBatchStatusEnum 1~4) */
    private Integer status;

    /** 实发日期 (置已发放时写) */
    private LocalDate payDate;

    /** 备注 */
    private String remark;
}
