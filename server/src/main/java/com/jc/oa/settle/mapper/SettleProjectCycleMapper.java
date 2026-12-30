package com.jc.oa.settle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.settle.entity.SettleProjectCycleEntity;
import org.apache.ibatis.annotations.Mapper;

/** 项目结算周期 mapper (单表查走 wrapper; 项目→周期唯一有效行)。 */
@Mapper
public interface SettleProjectCycleMapper extends BaseMapper<SettleProjectCycleEntity> {
}
