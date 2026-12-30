package com.jc.oa.base.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.entity.BaseTaskSettleEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 月度结算主表 mapper (已结月计数 group by 一条 SQL; 条件查走 wrapper 链式, 红线 19)。 */
@Mapper
public interface BaseTaskSettleMapper extends BaseMapper<BaseTaskSettleEntity> {

    /** 已结月计数行 */
    record TaskCountRow(long taskId, long cnt) {
    }

    /** 任务集 → 各自已结月数 (列表行缀) */
    @Select("""
            select task_id as taskId, count(*) as cnt
              from base_task_settle
             where deleted = false
               and task_id = any(string_to_array(#{taskIdsCsv}, ',')::bigint[])
             group by task_id
            """)
    List<TaskCountRow> countByTasks(@Param(BaseConstants.PARAM_TASK_IDS_CSV) String taskIdsCsv);
}
