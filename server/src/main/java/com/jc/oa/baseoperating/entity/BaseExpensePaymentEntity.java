package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地支出收付流水台账实体（V471 base_expense_payment；append-only 禁 UPDATE/DELETE）。
 */
@Getter
@Setter
@TableName(value = "base_expense_payment", autoResultMap = true)
public class BaseExpensePaymentEntity extends AppendOnlyEntity {

    private Long expenseId;
    private Long baseId;
    private LocalDate paidOn;
    private BigDecimal amount;
    private String payAccount;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String attachments;

    private String remark;
    private String serialNo;
    private String createdByName;

    /** 构造后立即固定创建时间语义（复用 createdAt 列） */
    public void stamp(LocalDateTime now) {
        setCreatedAt(now);
    }
}
