package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import lombok.EqualsAndHashCode;

/**
 * 基地门户月度计薪封账与批次联动实体（V494）。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = true)
@TableName("base_portal_payroll_freeze")
public class BasePortalPayrollFreezeEntity extends BaseEntity {

    private Integer zone;
    private Long baseId;
    private String ym;
    private Boolean payrollSealed;
    private Integer sealVersion;
    private String slipBatchStatus;
    private String payBatchStatus;
    private String payBatchId;
    private LocalDateTime sealedAt;
    private Long sealedBy;
    private LocalDateTime unsealedAt;
    private Long unsealedBy;
    private String unsealReason;
}
