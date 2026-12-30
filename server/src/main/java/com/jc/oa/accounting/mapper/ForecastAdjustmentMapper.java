package com.jc.oa.accounting.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import com.jc.oa.accounting.entity.ForecastAdjustmentEntity;

/** 剩余预估调整历史 mapper (accounting 本域 append-only 表) */
@Mapper
public interface ForecastAdjustmentMapper extends BaseMapper<ForecastAdjustmentEntity> {
}
