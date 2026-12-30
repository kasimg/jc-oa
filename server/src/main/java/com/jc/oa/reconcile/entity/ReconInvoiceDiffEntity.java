package com.jc.oa.reconcile.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 逐票结算开票差异核对当前状态 (V359 recon_invoice_diff; ticket 07): 一张销项发票一行。
 * 核对状态/异常进度分开记录; 确认快照落 biz_trail_record CONFIRM_SNAPSHOT (不可覆盖),
 * 本行 confirmed_* 仅保留当前有效确认, 依据变化重核后清空并使 basis_version 递增。
 */
@Getter
@Setter
@TableName(value = "recon_invoice_diff", autoResultMap = true)
public class ReconInvoiceDiffEntity extends BaseEntity {

    /** 销项发票 (fin_invoice.id, direction=1) */
    private Long invoiceId;

    private String invoiceNo;

    private Integer invoiceVersion;

    private BigDecimal invoiceAmount;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long projectId;

    private String projectCode;

    private String projectName;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long customerId;

    private String customerName;

    /** 关联客户结算期 id 数组 JSONB */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String linkedSettleIds;

    private BigDecimal linkedAmount;

    /** 结算开票差额 (未关联结算为空) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal diffAmount;

    /** 差额方向展示词: 结算较高/开票较高/一致/空 */
    private String diffSide;

    /** 核对状态: 待关联结算/一致/待确认/已确认 */
    private String checkState;

    /** 异常处理进度: 待办/待处理/处理中/已确认/已解决/空 */
    private String progressState;

    /** 核对依据版本 (依据变化递增) */
    private Integer basisVersion;

    /** 乐观锁版本 (补充说明/确认/重新核对 CAS 更新, 并发冲突报 RCN-0012) */
    private Integer lockVersion;

    /** 核对依据签名 */
    private String basisKey;

    /** 当前有效差异说明 */
    private String explanation;

    private String explainedBy;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime explainedAt;

    /** 当前有效确认快照 (biz_trail_record.id) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long confirmedTrailId;

    private String confirmedBy;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime confirmedAt;

    private String confirmedReason;

    private String confirmedConclusion;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal confirmedDiff;
}
