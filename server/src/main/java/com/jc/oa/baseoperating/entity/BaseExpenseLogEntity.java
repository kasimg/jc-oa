package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地支出操作留痕实体（V469 base_expense_log；append-only 禁 UPDATE/DELETE）。
 */
@Getter
@Setter
@TableName(value = "base_expense_log", autoResultMap = true)
public class BaseExpenseLogEntity extends AppendOnlyEntity {

    private Long expenseId;
    private String action;
    private Long operatorId;
    private String operatorName;
    private String reason;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String beforeJson;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String afterJson;

    /** 构造后立即固定创建时间语义（复用 createdAt 列） */
    public void stamp(LocalDateTime now) {
        setCreatedAt(now);
    }
}
