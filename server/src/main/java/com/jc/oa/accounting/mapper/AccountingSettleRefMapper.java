package com.jc.oa.accounting.mapper;

import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * settle 域跨域只读投影 (accounting 消费): 客户结算期、已结算供应商申请及明细;
 * 纯投影无聚合 (钦定 *RefMapper 形态), 合计与最终入账金额计算在 accounting 域内存完成。
 */
@Mapper
public interface AccountingSettleRefMapper {

    /** 客户结算期投影 (已录入哪怕零元也是有效金额) */
    record CustomerSettleRef(Long id, String period, BigDecimal amountTotal, String settlementMode) {
    }

    /** 该项目的全部客户结算期 (含零元记录) */
    @Select("""
        select id, period, amount_total as amountTotal, settlement_mode as settlementMode
        from settle_customer where deleted = false and project_id = #{projectId}
        order by id
        """)
    List<CustomerSettleRef> customerSettlements(@Param("projectId") Long projectId);

    /** 已结算供应商申请明细投影 (无明细的申请行也保留, 回退 apply_amount_total) */
    record SettledApplyRef(Long applyId, String period, BigDecimal applyAmountTotal,
            BigDecimal finalAmount, BigDecimal amount, Integer coef, BigDecimal bonus) {
    }

    /** 该项目状态=已结算 (5) 的供应商申请及明细 */
    @Select("""
        select a.id as applyId, a.period as period, a.amount_total as applyAmountTotal,
        l.final_amount as finalAmount, l.amount as amount, l.coef as coef, l.bonus as bonus
        from settle_apply a
        left join settle_apply_line l on l.apply_id = a.id and l.deleted = false
        where a.deleted = false and a.project_id = #{projectId} and a.status = 5
        order by a.id, l.id
        """)
    List<SettledApplyRef> settledApplyLines(@Param("projectId") Long projectId);
}
