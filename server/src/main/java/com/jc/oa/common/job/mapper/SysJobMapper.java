package com.jc.oa.common.job.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.common.job.entity.SysJobEntity;
import org.apache.ibatis.annotations.Mapper;

/** sys_job mapper (单表查改走 wrapper, 零 XML) */
@Mapper
public interface SysJobMapper extends BaseMapper<SysJobEntity> {
}
