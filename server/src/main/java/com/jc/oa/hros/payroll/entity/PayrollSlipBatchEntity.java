package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 工资条发放批 (V157 hros_sal_slip_batch; 原站 hr_payslip 形态, 发放渠道仅站内信)。
 * 行在 hros_sal_slip_row (batch_id); 与 V155 hros_sal_payslip (发放到账) 分表两语义。
 */
@Getter
@Setter
@TableName("hros_sal_slip_batch")
public class PayrollSlipBatchEntity extends BaseEntity {

    /** 薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬) */
    private Integer zone;

    /** 所属基地 ID (V463: zone=2 必填, zone=0/1 恒空) */
    private Long baseId;

    /** 批名 (未删行内唯一, 「X月工资条」自拟) */
    private String name;

    /** 统计年 */
    private Integer statYear;

    /** 统计月 */
    private Integer statMonth;

    /** 状态 (PayrollSlipBatchStatusEnum 1 未发送 / 2 已发送) */
    private Integer status;

    /** 发送时间 (置已发送时写) */
    private LocalDateTime sentAt;

    /** 批行数快照 (建批时写定) */
    private Integer slipCount;

    /** 备注 */
    private String remark;
}
