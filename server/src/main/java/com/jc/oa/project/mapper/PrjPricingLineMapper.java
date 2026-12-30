package com.jc.oa.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.project.entity.PrjPricingLineEntity;
import org.apache.ibatis.annotations.Mapper;

/** 执行环节一级明细 mapper (单表查走 wrapper)。 */
@Mapper
public interface PrjPricingLineMapper extends BaseMapper<PrjPricingLineEntity> {
}
