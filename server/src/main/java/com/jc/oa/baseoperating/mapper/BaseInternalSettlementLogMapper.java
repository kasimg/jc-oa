package com.jc.oa.baseoperating.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 基地内部结算更正留痕 Mapper（append-only 仅允许 insert 与 select）。
 */
@Mapper
public interface BaseInternalSettlementLogMapper extends BaseMapper<BaseInternalSettlementLogEntity> {
}
