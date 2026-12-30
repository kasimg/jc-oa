package com.jc.oa.base.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.entity.BaseTaskSettleLogEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 量结留痕 mapper (append-only: 写侧只插不改不删; 任务留痕清单 @Select 显式列)。
 */
@Mapper
public interface BaseTaskSettleLogMapper extends BaseMapper<BaseTaskSettleLogEntity> {

    /** 任务留痕清单 (任务详情壳; 新在前) */
    @Select("""
            select id, task_id, ym, content, operator_name, created_by, created_at
              from base_task_settle_log
             where task_id = #{id}
             order by created_at desc, id desc
            """)
    List<BaseTaskSettleLogEntity> listByTask(@Param(BaseConstants.PARAM_ID) long taskId);
}
