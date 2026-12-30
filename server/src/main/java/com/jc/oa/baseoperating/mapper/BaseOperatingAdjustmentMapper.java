package com.jc.oa.baseoperating.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.baseoperating.entity.BaseOperatingAdjustmentEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 基地经营微调层 Mapper（append-only，仅 INSERT 与 SELECT）。
 */
@Mapper
public interface BaseOperatingAdjustmentMapper extends BaseMapper<BaseOperatingAdjustmentEntity> {
}
