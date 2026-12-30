package com.jc.oa.customer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.customer.entity.CusCustomerContactEntity;
import org.apache.ibatis.annotations.Mapper;

/** cus_customer_contact mapper (V295; 主数据子表禁物理 DELETE, 增量维护 + 逻辑删) */
@Mapper
public interface CusCustomerContactMapper extends BaseMapper<CusCustomerContactEntity> {
}