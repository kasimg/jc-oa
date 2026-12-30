package com.jc.oa.ar.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.ar.entity.FinReceivableReceiptEntity;
import org.apache.ibatis.annotations.Mapper;

/** 客户回款到账记录 mapper (append-only 单表查走 wrapper, 零 XML)。 */
@Mapper
public interface FinReceivableReceiptMapper extends BaseMapper<FinReceivableReceiptEntity> {
}
