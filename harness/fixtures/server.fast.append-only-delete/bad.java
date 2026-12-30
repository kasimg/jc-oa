package com.jc.oa.msg.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.job.entity.SysJobRunEntity;
import com.jc.oa.common.job.mapper.SysJobRunMapper;

/** fixture bad: 删 append-only 表 (sys_job_run) 却不登记 —— 应报红线 18。 */
public class BadFixture {

    private final SysJobRunMapper runMapper;

    public void wipeAll(Long jobId) {
        runMapper.delete(Wrappers.<SysJobRunEntity>lambdaQuery().eq(SysJobRunEntity::getJobId, jobId));
    }
}
