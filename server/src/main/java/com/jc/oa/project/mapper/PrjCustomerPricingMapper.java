package com.jc.oa.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.project.entity.PrjCustomerPricingEntity;
import org.apache.ibatis.annotations.Mapper;

/** 客户计价行 mapper (单表 CRUD 走 wrapper 链式, 无手写 SQL)。 */
@Mapper
public interface PrjCustomerPricingMapper extends BaseMapper<PrjCustomerPricingEntity> {
}
