package com.jc.oa.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.system.entity.SysUserEntity;
import org.apache.ibatis.annotations.Mapper;

/** sys_user mapper (单表简单查走 wrapper, §2.6-8) */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUserEntity> {
}
