package com.jc.oa.accounting.mapper;

import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * expense 域跨域只读投影 (accounting 消费): 项目专项费用行与已被费用关联的报销单号;
 * 纯投影无聚合 (钦定 *RefMapper 形态), 其他费用合计与去重在 accounting 域内存完成。
 */
@Mapper
public interface AccountingExpenseRefMapper {

    /** 项目专项费用投影 (已确认金额计入其他费用) */
    record ProjectExpenseRef(Long id, String code, Long projectId, String attributionMonth,
            BigDecimal amount) {
    }

    @Select("""
        select id, code, project_id as projectId, attribution_month as attributionMonth, amount
        from fin_expense
        where deleted = false and kind = 'project' and project_id = #{projectId}
        order by id
        """)
    List<ProjectExpenseRef> projectExpenses(@Param("projectId") Long projectId);

    /** 已被有效费用记录关联的项目报销单号 (这些报销由费用行统一计一次) */
    @Select("""
        select v.voucher_ref as reimCode
        from fin_expense_voucher v
        join fin_expense e on e.id = v.expense_id
        where v.deleted = false and v.voucher_type = 'reim' and e.deleted = false
        order by v.id
        """)
    List<String> linkedReimCodes();
}
