package com.jc.oa.system.config.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.system.config.entity.SysDictTypeEntity;
import org.apache.ibatis.annotations.Mapper;

/** sys_dict_type mapper (单表查走 wrapper, §2.6-8) */
@Mapper
public interface SysDictTypeMapper extends BaseMapper<SysDictTypeEntity> {
}
