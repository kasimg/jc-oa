package com.jc.oa.supplier.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.supplier.entity.SupContactEntity;
import org.apache.ibatis.annotations.Mapper;

/** SupContact mapper (单表查走 wrapper, 零 XML) */
@Mapper
public interface SupContactMapper extends BaseMapper<SupContactEntity> {
}
