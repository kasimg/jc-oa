package com.jc.oa.expense.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 费用关联凭证 (V385 fin_expense_voucher): 发票 / 项目报销单 / 其他补充凭证。
 * 银行流水核销走 bank_flow_match (doc_code = 费用单号), 读侧另行合并展示。
 */
@Getter
@Setter
@TableName("fin_expense_voucher")
public class ExpenseVoucherEntity extends BaseEntity {

    /** 费用记录 id (fin_expense.id) */
    private Long expenseId;

    /** 凭证类型: invoice / reim / other */
    private String voucherType;

    /** 凭证引用 (发票号 / 报销单号 / 补充凭证说明) */
    private String voucherRef;

    /** 跨域数字主键 (报销单 id 可回填, 其余留空) */
    private Long voucherId;

    /** 凭证金额 (可选, 入账到分) */
    private BigDecimal amount;

    /** 备注 */
    private String note;
}
