package com.jc.oa.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.project.entity.PrjFactorEntity;
import org.apache.ibatis.annotations.Mapper;

/** 因子池 mapper (单表查走 wrapper)。 */
@Mapper
public interface PrjFactorMapper extends BaseMapper<PrjFactorEntity> {
}
