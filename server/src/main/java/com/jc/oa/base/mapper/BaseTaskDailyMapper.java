package com.jc.oa.base.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.base.entity.BaseTaskDailyEntity;
import org.apache.ibatis.annotations.Mapper;

/** 任务日报 mapper (同天覆盖 = 先查后改或删旧插新; 条件查走 wrapper 链式)。 */
@Mapper
public interface BaseTaskDailyMapper extends BaseMapper<BaseTaskDailyEntity> {
}
