package com.jc.oa.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.system.entity.SysLoginLogEntity;
import org.apache.ibatis.annotations.Mapper;

/** sys_login_log mapper (append-only: 仅 insert/select, 禁 update/delete 方法暴露) */
@Mapper
public interface SysLoginLogMapper extends BaseMapper<SysLoginLogEntity> {
}
