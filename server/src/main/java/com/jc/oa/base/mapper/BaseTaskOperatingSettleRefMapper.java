package com.jc.oa.base.mapper;

import com.jc.oa.base.BaseConstants;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地经营任务按月版本化量结只读反查投影 (红线 19b: 禁写)。
 * 供 base 域分流校验 OPERATING 任务的月度锁 (仅看 ACTIVE 状态) 及 App task-view 读取生效量结。
 */
@Mapper
public interface BaseTaskOperatingSettleRefMapper {

    /** 生效量结摘要行 */
    record OpSettleRow(long id, String ym, String settledName, LocalDateTime settledAt, BigDecimal totalQty) {
    }

    /** 生效量结逐人明细平铺行 (无 SQL 聚合，供 Java 侧按 empId 汇总) */
    record OpSettleDailyRow(long empId, String empName, BigDecimal qty) {
    }

    /** 指定任务×月份是否存在生效中 (ACTIVE) 的量结版本 */
    @Select("""
            select exists(
                select 1 from base_op_task_settle
                 where task_id = #{taskId}
                   and ym = #{ym}
                   and status = 'ACTIVE'
                   and deleted = false
            )
            """)
    boolean hasActiveSettle(@Param(BaseConstants.PARAM_TASK_ID) long taskId,
            @Param(BaseConstants.PARAM_YM) String ym);

    /** 指定任务全部生效中 (ACTIVE) 量结版本 */
    @Select("""
            select id, ym, settled_name as settledName, settled_at as settledAt, total_qty as totalQty
              from base_op_task_settle
             where task_id = #{taskId}
               and status = 'ACTIVE'
               and deleted = false
             order by ym desc
            """)
    List<OpSettleRow> activeSettles(@Param(BaseConstants.PARAM_TASK_ID) long taskId);

    /** 指定量结版本的逐人逐日原始产量行 (只读平铺投影，无聚合) */
    @Select("""
            select emp_id as empId, emp_name as empName, qty
              from base_op_task_settle_daily
             where settle_id = #{settleId}
               and deleted = false
             order by emp_id asc, report_date asc
            """)
    List<OpSettleDailyRow> settleDailyRows(@Param(BaseConstants.PARAM_SETTLE_ID) long settleId);
}
