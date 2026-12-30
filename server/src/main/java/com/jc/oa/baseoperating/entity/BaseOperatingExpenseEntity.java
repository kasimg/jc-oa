package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 单基地支出主表实体（V469 base_operating_expense）：
 * need_payment=TRUE 为「基地支出申请表」终审入账的需付款单（整单审批字段冻结）；
 * need_payment=FALSE 为授权人员直接登记的「仅备案」已付费用（单列，不进入 AP 与差额）。
 */
@Getter
@Setter
@TableName(value = "base_operating_expense", autoResultMap = true)
public class BaseOperatingExpenseEntity extends BaseEntity {

    private String code;
    private Long baseId;
    private String baseName;
    private Long categoryId;
    private String categoryName;
    private Boolean needPayment;
    private BigDecimal amount;
    private LocalDate occurredOn;
    private String attributionMonth;
    private String reason;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String attachments;

    private Long approvalFormId;
    private String payerEntity;
    private String payeeName;
    private String payeeBank;
    private String payeeAccount;
    private LocalDate expectedPayDate;
    private Long applicantUserId;
    private String applicantName;
    private LocalDateTime approvedAt;
    private Long copiedFromId;

    private Long operatorUserId;
    private String operatorName;
    private LocalDateTime recordedAt;

    private Boolean followUpStopped;
    private String followUpNote;
    private Long followUpBy;
    private LocalDateTime followUpAt;

    private Boolean voided;
    private String voidReason;
    private Long voidedBy;
    private String voidedByName;
    private LocalDateTime voidedAt;
}
