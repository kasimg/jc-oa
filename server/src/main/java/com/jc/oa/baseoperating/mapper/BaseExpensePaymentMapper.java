package com.jc.oa.baseoperating.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.entity.BaseExpensePaymentEntity;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地支出收付流水台账 Mapper（append-only：只许 insert 与只读查询，永不 update/delete）。
 */
@Mapper
public interface BaseExpensePaymentMapper extends BaseMapper<BaseExpensePaymentEntity> {

    /** 支出单收付聚合投影 */
    record PaymentAggRow(Long expenseId, long paymentCount, BigDecimal netPaid) {
    }

    @Select("""
        select count(*)
          from base_expense_payment
         where expense_id = #{expenseId}
        """)
    long countByExpenseId(@Param(BaseOperatingConstants.PARAM_EXPENSE_ID) long expenseId);

    @Select("""
        select coalesce(sum(amount), 0)
          from base_expense_payment
         where expense_id = #{expenseId}
        """)
    BigDecimal sumAmountByExpenseId(@Param(BaseOperatingConstants.PARAM_EXPENSE_ID) long expenseId);

    @Select("""
        select count(*)
          from base_expense_payment
         where serial_no = #{serialNo}
        """)
    long countBySerialNo(@Param(BaseOperatingConstants.PARAM_SERIAL_NO) String serialNo);

    @Select("""
        <script>
        select expense_id,
               count(*) as payment_count,
               coalesce(sum(amount), 0) as net_paid
          from base_expense_payment
         where expense_id in
         <foreach collection="expenseIds" item="id" open="(" separator="," close=")">
           #{id}
         </foreach>
         group by expense_id
        </script>
        """)
    List<PaymentAggRow> aggregateByExpenseIds(@Param("expenseIds") Collection<Long> expenseIds);
}
