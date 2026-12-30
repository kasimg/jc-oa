package com.jc.oa.base.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.entity.BaseTaskMemberEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 任务成员 mapper (在册计数 group by 一条 SQL; 条件查走 wrapper 链式, 红线 19)。 */
@Mapper
public interface BaseTaskMemberMapper extends BaseMapper<BaseTaskMemberEntity> {

    /** 在册成员计数行 */
    record TaskCountRow(long taskId, long cnt) {
    }

    /** 任务集 → 各自在册成员数 (列表行缀; CSV 走 any 同 TaskMainMapper.batchStats 先例) */
    @Select("""
            select task_id as taskId, count(*) as cnt
              from base_task_member
             where deleted = false and quit_date is null
               and task_id = any(string_to_array(#{taskIdsCsv}, ',')::bigint[])
             group by task_id
            """)
    List<TaskCountRow> countActiveByTasks(@Param(BaseConstants.PARAM_TASK_IDS_CSV) String taskIdsCsv);
}
