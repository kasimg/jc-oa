package com.jc.oa.ar.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.ar.entity.FinInvoiceLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * fin_invoice_log mapper (append-only, 零 XML; 仅 insert, bootstrap 不读)。
 */
@Mapper
public interface FinInvoiceLogMapper extends BaseMapper<FinInvoiceLogEntity> {
}
