package com.jc.oa.common.job.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.common.job.entity.SysJobRunEntity;
import org.apache.ibatis.annotations.Mapper;

/** sys_job_run mapper (append-only 只 insert + 按 job 查/清超额) */
@Mapper
public interface SysJobRunMapper extends BaseMapper<SysJobRunEntity> {
}
