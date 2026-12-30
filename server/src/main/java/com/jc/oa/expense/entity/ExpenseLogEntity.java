package com.jc.oa.expense.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 费用留痕 (V385 fin_expense_log, append-only): 保留变更原因与变更前后快照,
 * 关联原费用记录; 更正/退款/归属调整后受影响的旧月与新月均可在快照中追溯。
 */
@Getter
@Setter
@TableName(value = "fin_expense_log", autoResultMap = true)
public class ExpenseLogEntity extends AppendOnlyEntity {

    /** 费用记录 id (fin_expense.id) */
    private Long expenseId;

    /** 动作: CREATE/CORRECT/REFUND/ATTRIBUTE/PAY/LINK */
    private String action;

    /** 变更原因 */
    private String reason;

    /** 变更前快照 */
    @TableField(value = "before_json", typeHandler = JsonbTypeHandler.class)
    private String beforeJson;

    /** 变更后快照 */
    @TableField(value = "after_json", typeHandler = JsonbTypeHandler.class)
    private String afterJson;

    /** 操作人显示名快照 */
    private String operatorName;
}
