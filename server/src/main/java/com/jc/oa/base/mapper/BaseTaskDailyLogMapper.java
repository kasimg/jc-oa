package com.jc.oa.base.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.entity.BaseTaskDailyLogEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 任务量留痕 mapper (V238 append-only): 写只有 insert (永不 UPDATE/DELETE),
 * 聚合计数一条 @Select (红线 19: group by 走注解 SQL)。消费 = 日报落痕与总览「修改次数」。
 */
@Mapper
public interface BaseTaskDailyLogMapper extends BaseMapper<BaseTaskDailyLogEntity> {

    /** 修改计数行 (任务×人) */
    record EditCountRow(long taskId, long empId, long editCount) {
    }

    /** 区间内任务×人修改次数 (值变即落痕 → 计数 = daily_log 行数; append-only 无 deleted 列) */
    @Select("""
            select task_id, emp_id, count(*) as edit_count
              from base_task_daily_log
             where task_id = any(string_to_array(#{taskIdsCsv}, ',')::bigint[])
               and report_date between #{fromDate} and #{toDate}
             group by task_id, emp_id
            """)
    List<EditCountRow> editCounts(@Param(BaseConstants.PARAM_TASK_IDS_CSV) String taskIdsCsv,
            @Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate);

    /** 区间内任务×人×日留痕明细 (▲历史浮层数据源; 时刻升序, 改回原值两条如实并排) */
    @Select("""
            select old_qty, new_qty, self_flag, operator_name, created_at
              from base_task_daily_log
             where task_id = #{taskId} and emp_id = #{empId}
               and report_date = #{reportDate}
             order by created_at, id
            """)
    List<HistoryRow> histories(@Param(BaseConstants.PARAM_TASK_ID) long taskId,
            @Param(BaseConstants.PARAM_EMP_ID) long empId,
            @Param("reportDate") LocalDate reportDate);

    /** 历史明细行 (旧量→新量/代改标识/操作人/时刻) */
    record HistoryRow(BigDecimal oldQty, BigDecimal newQty, boolean selfFlag,
            String operatorName, LocalDateTime createdAt) {
    }
}
