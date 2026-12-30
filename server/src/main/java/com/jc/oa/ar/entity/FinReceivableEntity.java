package com.jc.oa.ar.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

/**
 * 应收单 (V16 fin_receivable, 三态 整理中→已录入→已回款)。
 * 列 → 前端键映射单源见 docs/api-contracts/ar.md §1; 前端 id 即本表 code (AR-yymm-NN)。
 * settleFiles 附件载体不在本表 (V16/V17/V31 均无该列) —— 落 sys_field_data
 * (biz_object='fin_receivable', 契约 §5-C1, 读侧 ArRefMapper), 实现报告已确认。
 */
@Getter
@Setter
@TableName("fin_receivable")
public class FinReceivableEntity extends BaseEntity {

    /** 单号 (uk 唯一, 前端 id 直出; 服务端生成 AR-yymm-NN 月内递增) */
    private String code;

    /** 客户 (cus_customer, NOT NULL) → 前端 customer = String.valueOf(id) */
    private Long customerId;

    /** 客户名快照 (读侧不输出, 客户名由前端主档现查) */
    private String customerName;

    /** 项目 (prj_project, 可空) → 前端 proj = code 反查 */
    private Long projectId;

    /** 项目名快照 (读侧不输出) */
    private String projectName;

    /** 关联发票 (fin_invoice, 可空) — 读侧不输出 id */
    private Long invoiceId;

    /** 关联发票号快照 → 前端 invoice (可空, 读侧 "") */
    private String invoiceNo;

    /** 含税金额 → 前端 amount (CHECK > 0) */
    private BigDecimal amount;

    /** 状态: 0 整理中 1 已录入 2 已回款 → 前端 state 中文 */
    private Integer status;

    /** 约定回款日 → 前端 due (可空, 读侧 "") */
    private LocalDate dueOn;

    /** 实际回款日 → 前端 gotAt (可空, 读侧 ""; confirm-pay 落当日) */
    private LocalDate receivedOn;

    /** 客户结算单文件名留痕 (V16 差异#2, 单文件; 前端多文件数组走 sys_field_data, 本列保底不输出) */
    private String custBillName;

    /** 客户结算单上传人 (V16, 本域不输出) */
    private String custBillUploadedByName;

    /** 客户结算单上传时间 (V16, 本域不输出) */
    private LocalDateTime custBillUploadedAt;

    /** 备注 → 前端 remark (可空, 读侧 "") */
    private String remark;
}
