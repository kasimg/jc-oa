package com.jc.oa.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.system.entity.SysDeptEntity;
import org.apache.ibatis.annotations.Mapper;

/** SysDeptEntity mapper (单表简单查走 wrapper, §2.6-8) */
@Mapper
public interface SysDeptMapper extends BaseMapper<SysDeptEntity> {
}
