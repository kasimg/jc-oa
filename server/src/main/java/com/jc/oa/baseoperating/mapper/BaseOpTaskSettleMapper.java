package com.jc.oa.baseoperating.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地经营任务月度量结版本 mapper。
 */
@Mapper
public interface BaseOpTaskSettleMapper extends BaseMapper<BaseOpTaskSettleEntity> {

    /** 任务生效中量结月计数 */
    record TaskSettleCountRow(long taskId, long cnt) {
    }

    /** 批量统计各任务生效中 (ACTIVE) 量结月数 */
    @Select("""
            select task_id as taskId, count(*) as cnt
              from base_op_task_settle
             where deleted = false
               and status = 'ACTIVE'
               and task_id = any(string_to_array(#{taskIdsCsv}, ',')::bigint[])
             group by task_id
            """)
    List<TaskSettleCountRow> countActiveByTasks(@Param(BaseOperatingConstants.PARAM_TASK_IDS_CSV) String taskIdsCsv);
}
