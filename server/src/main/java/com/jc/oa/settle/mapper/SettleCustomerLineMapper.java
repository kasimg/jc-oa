package com.jc.oa.settle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * settle_customer_line mapper (单表查走 wrapper, 零 XML) —— 按 customer_id 装载/重建快照行。
 */
@Mapper
public interface SettleCustomerLineMapper extends BaseMapper<SettleCustomerLineEntity> {
}
