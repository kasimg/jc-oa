package com.jc.oa.demand.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.demand.entity.DemandLogEntity;
import org.apache.ibatis.annotations.Mapper;

/** 需求流水 mapper (append-only; 只 insert 与 select, 禁 UPDATE/DELETE)。 */
@Mapper
public interface DemandLogMapper extends BaseMapper<DemandLogEntity> {
}