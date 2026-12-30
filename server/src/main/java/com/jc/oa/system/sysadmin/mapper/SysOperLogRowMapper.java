package com.jc.oa.system.sysadmin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.system.sysadmin.entity.SysOperLogEntity;
import org.apache.ibatis.annotations.Mapper;

/** sys_oper_log 审计流水 mapper (append-only, 本域只插不改) */
@Mapper
public interface SysOperLogRowMapper extends BaseMapper<SysOperLogEntity> {
}
