package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 工资条行 (V157 hros_sal_slip_row; 批×员工唯一)。
 * 列值快照自来源已确认月度单; 自助确认状态机 0 未确认 / 1 已确认 / 2 有异议 (确认后仍可转异议)。
 */
@Getter
@Setter
@TableName("hros_sal_slip_row")
public class PayrollSlipRowEntity extends BaseEntity {

    /** 薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬) */
    private Integer zone;

    /** 所属基地 ID (V463: zone=2 必填, zone=0/1 恒空) */
    private Long baseId;

    /** 批 (hros_sal_slip_batch) */
    private Long batchId;

    /** 员工 (hros_employee) */
    private Long employeeId;

    /** 来源已确认月度单 */
    private Long monthlyId;

    /** 来源薪资组快照 */
    private Long groupId;

    /** 来源模板快照 */
    private Long templateId;

    /** 应发合计 */
    private BigDecimal grossAmount;

    /** 个税 */
    private BigDecimal taxAmount;

    /** 实发合计 */
    private BigDecimal netAmount;

    /** 列值快照 ([{itemId,itemName,amount}]) */
    private String itemValues;

    /** 确认状态 (PayrollSlipConfirmStatusEnum 0/1/2) */
    private Integer confirmStatus;

    /** 确认时间 */
    private LocalDateTime confirmedAt;

    /** 异议内容 */
    private String feedbackText;

    /** 异议提交时间 */
    private LocalDateTime feedbackAt;

    /** HR 标记已处理 */
    private Boolean feedbackHandled;

    /** 标记处理时间 */
    private LocalDateTime handledAt;

    /** 来源封账版本号 (V467: 对应 hros_sal_group_month.seal_version) */
    private Integer sealVersion;
}
