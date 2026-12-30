package com.jc.oa.fin.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * fin 域读取费用实付与报销关联的只读投影 (ticket 05): 现金支出中「单据只补未核销部分」
 * 需要费用实付行、费用↔报销关联与已付款报销金额; 纯投影无聚合, 口径计算在 fin 域内存完成.
 */
@Mapper
public interface FinExpenseRefMapper {

    /** 已记录实际收付的费用行 */
    record ExpensePayRef(Long id, String code, String kind, Long projectId, LocalDate paidOn,
            BigDecimal paidAmount) {
    }

    /** 费用记录↔项目报销单关联行 */
    record ExpenseReimLink(String expenseCode, String reimCode) {
    }

    /** 已付款项目报销单 (state=3) */
    record PaidReimRef(String code, BigDecimal amount) {
    }

    /** 有实际收付金额的费用 (现金流按真实收付日期) */
    @Select("""
        select id, code, kind, project_id as projectId, paid_on as paidOn,
        paid_amount as paidAmount
        from fin_expense
        where deleted = false and paid_on is not null
          and paid_amount is not null and paid_amount > 0
        order by id
        """)
    List<ExpensePayRef> paidExpenses();

    /** 全量费用↔报销单关联 (含已转待归属/公共的费用, 防同笔重复计实付) */
    @Select("""
        select e.code as expenseCode, v.voucher_ref as reimCode
        from fin_expense_voucher v
        join fin_expense e on e.id = v.expense_id
        where v.deleted = false and v.voucher_type = 'reim' and e.deleted = false
        order by v.id
        """)
    List<ExpenseReimLink> expenseReimLinks();

    /** 已付款报销单金额 (前端报销挂载腿按单号抵扣; 用于避免关联费用后重复计实付) */
    @Select("""
        select code, amount from reim_reimbursement
        where deleted = false and state = 3
        order by id
        """)
    List<PaidReimRef> paidReims();
}
