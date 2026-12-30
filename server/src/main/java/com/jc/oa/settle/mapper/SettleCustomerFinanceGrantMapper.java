package com.jc.oa.settle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.settle.entity.SettleCustomerFinanceGrantEntity;
import org.apache.ibatis.annotations.Mapper;

/** 客户结算财务项目授权 mapper (单表查走 wrapper; 项目×财务唯一有效行)。 */
@Mapper
public interface SettleCustomerFinanceGrantMapper extends BaseMapper<SettleCustomerFinanceGrantEntity> {
}
