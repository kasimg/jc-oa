package com.jc.oa.settle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.settle.entity.SettleUrgeLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * settle_urge_log mapper (单表查走 wrapper, 零 XML) —— append-only code 递增。
 */
@Mapper
public interface SettleUrgeLogMapper extends BaseMapper<SettleUrgeLogEntity> {
}
