package com.jc.oa.customer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.customer.entity.CusCustomerInvoiceEntity;
import org.apache.ibatis.annotations.Mapper;

/** cus_customer_invoice mapper (§2.6-7: 主数据子表禁物理 DELETE, 整单覆盖走逻辑删) */
@Mapper
public interface CusCustomerInvoiceMapper extends BaseMapper<CusCustomerInvoiceEntity> {
}
