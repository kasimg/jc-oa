package com.jc.oa.ar.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.ar.entity.FinInvoiceSettleLinkEntity;
import org.apache.ibatis.annotations.Mapper;

/** 发票↔客户结算期关联 mapper (单表查走 wrapper, 零 XML; 唯一索引兜底重复/并发抢占)。 */
@Mapper
public interface FinInvoiceSettleLinkMapper extends BaseMapper<FinInvoiceSettleLinkEntity> {
}
