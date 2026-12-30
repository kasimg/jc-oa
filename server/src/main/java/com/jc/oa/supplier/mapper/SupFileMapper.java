package com.jc.oa.supplier.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.supplier.entity.SupFileEntity;
import org.apache.ibatis.annotations.Mapper;

/** SupFile mapper (单表查走 wrapper, 零 XML) */
@Mapper
public interface SupFileMapper extends BaseMapper<SupFileEntity> {
}
