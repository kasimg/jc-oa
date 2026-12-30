package com.jc.oa.settle.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 费用域跨域只读投影 (ticket 05): 已确认项目专项费用行与已关联费用记录的报销单号,
 * 供其他应付合并与防重复计算 (纯投影无聚合, 口径计算在 settle 域内存完成).
 */
@Mapper
public interface SettleExpenseRefMapper {

    /** 有效项目专项费用投影 (kind=project, 归属月非空) */
    record ProjectExpenseRef(Long id, String code, Long projectId, String attributionMonth,
            BigDecimal amount) {
    }

    /** 全量有效项目专项费用 (deleted=false 由实体逻辑删语义即库列过滤) */
    @Select("""
        select id, code, project_id as projectId, attribution_month as attributionMonth, amount
        from fin_expense
        where deleted = false and kind = 'project'
          and project_id is not null and attribution_month is not null
        order by id
        """)
    List<ProjectExpenseRef> projectExpenses();

    /** 已被有效费用记录关联的项目报销单号 (这些报销的成本由费用行统一计一次) */
    @Select("""
        select v.voucher_ref as reimCode
        from fin_expense_voucher v
        join fin_expense e on e.id = v.expense_id
        where v.deleted = false and v.voucher_type = 'reim' and e.deleted = false
        order by v.id
        """)
    List<String> linkedReimCodes();

    /** 费用全量投影 (经营分析: 项目/待归属/公共费用归属月与实际收付日期) */
    record ExpenseFactRef(Long id, String code, String kind, Long projectId,
            String attributionMonth, LocalDate paidOn, BigDecimal paidAmount, BigDecimal amount) {
    }

    /** 全量有效费用 (纯投影无聚合; 待归属/公共不挂项目) */
    @Select("""
        select id, code, kind, project_id as projectId, attribution_month as attributionMonth,
        paid_on as paidOn, paid_amount as paidAmount, amount
        from fin_expense
        where deleted = false
        order by id
        """)
    List<ExpenseFactRef> allExpenses();

    /** 费用↔报销单关联投影 (含关联费用实付, 供经营分析现金去重) */
    record ExpenseReimLinkRef(String reimCode, String expenseCode, LocalDate expensePaidOn,
            BigDecimal expensePaidAmount) {
    }

    @Select("""
        select v.voucher_ref as reimCode, e.code as expenseCode,
        e.paid_on as expensePaidOn, e.paid_amount as expensePaidAmount
        from fin_expense_voucher v
        join fin_expense e on e.id = v.expense_id
        where v.deleted = false and v.voucher_type = 'reim' and e.deleted = false
        order by v.id
        """)
    List<ExpenseReimLinkRef> reimLinks();
}
