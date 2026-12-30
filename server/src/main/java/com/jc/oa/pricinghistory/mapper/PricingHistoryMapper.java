package com.jc.oa.pricinghistory.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.pricinghistory.entity.PricingHistoryEntity;
import org.apache.ibatis.annotations.Mapper;

/** 历史计价台账 Mapper (只由本域写服务追加) */
@Mapper
public interface PricingHistoryMapper extends BaseMapper<PricingHistoryEntity> {
}
