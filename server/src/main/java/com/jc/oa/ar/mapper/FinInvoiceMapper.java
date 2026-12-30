package com.jc.oa.ar.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * fin_invoice mapper (单表查走 wrapper, 零 XML)。
 * 排序 (契约 §1: date DESC, no DESC) 在 service 组装; 发票号尾数递增也在 service 查 wrapper。
 */
@Mapper
public interface FinInvoiceMapper extends BaseMapper<FinInvoiceEntity> {
}
