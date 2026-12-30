package com.jc.oa.base.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.base.entity.BaseTaskSettleRowEntity;
import org.apache.ibatis.annotations.Mapper;

/** 月度结算明细 mapper (条件查走 wrapper 链式, 红线 19)。 */
@Mapper
public interface BaseTaskSettleRowMapper extends BaseMapper<BaseTaskSettleRowEntity> {
}
