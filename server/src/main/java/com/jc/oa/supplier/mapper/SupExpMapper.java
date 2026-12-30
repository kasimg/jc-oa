package com.jc.oa.supplier.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.supplier.entity.SupExpEntity;
import org.apache.ibatis.annotations.Mapper;

/** SupExp mapper (单表查走 wrapper, 零 XML) */
@Mapper
public interface SupExpMapper extends BaseMapper<SupExpEntity> {
}
