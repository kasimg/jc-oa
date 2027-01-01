package com.jc.oa.baseoperating.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.baseoperating.entity.BasePortalDailyEntryEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 基地门户每日分任务工时与产量统一录入表 Mapper。
 */
@Mapper
public interface BasePortalDailyEntryMapper extends BaseMapper<BasePortalDailyEntryEntity> {
}
