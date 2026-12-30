package com.jc.oa.customer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.customer.entity.CusCustomerLogEntity;
import org.apache.ibatis.annotations.Mapper;

/** cus_customer_log mapper (append-only: 只插入, 永不 UPDATE/DELETE, §2.6-7) */
@Mapper
public interface CusCustomerLogMapper extends BaseMapper<CusCustomerLogEntity> {
}
