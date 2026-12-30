package com.jc.oa.common.job.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.entity.SysJobEntity;
import com.jc.oa.common.job.entity.SysJobRunEntity;
import com.jc.oa.common.job.mapper.SysJobMapper;
import com.jc.oa.common.job.mapper.SysJobRunMapper;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 定时任务落库写服务 (2026-11-14 定时任务刀): 引擎只管编排, 一切 DB 写收在这里
 * (红线 19c 写点在事务注解下; 引擎里直写 mapper 会被 TxnBoundaryTest 拦)。
 *
 * <p>流水与状态回写分两条路: append-only 的 run 行只 insert, sys_job 的状态列可 update。</p>
 */
@Service
@RequiredArgsConstructor
public class JobRunWriteService {

    private final SysJobMapper jobMapper;
    private final SysJobRunMapper runMapper;

    /** 落一条执行流水 + 回写 sys_job 的 last_status/last_fire_time */
    @Transactional
    public void record(SysJobEntity job, String triggerType, String status, String errorBrief, long durationMs,
            LocalDateTime startedAt) {
        SysJobRunEntity run = new SysJobRunEntity();
        run.setJobId(job.getId());
        run.setTriggerType(triggerType);
        run.setStatus(status);
        run.setStartedAt(startedAt);
        run.setDurationMs((int) Math.min(durationMs, Integer.MAX_VALUE));
        run.setErrorBrief(errorBrief);
        runMapper.insert(run);
        jobMapper.update(null, Wrappers.<SysJobEntity>lambdaUpdate()
                .eq(SysJobEntity::getId, job.getId())
                .set(SysJobEntity::getLastStatus, status)
                .set(SysJobEntity::getLastFireTime, startedAt));
    }

    /** 推进下次触发时刻 (只动 next_fire_time, 不整行回写防覆盖并发编辑) */
    @Transactional
    public void advanceNext(Long jobId, LocalDateTime next) {
        jobMapper.update(null, Wrappers.<SysJobEntity>lambdaUpdate()
                .eq(SysJobEntity::getId, jobId)
                .set(SysJobEntity::getNextFireTime, next));
    }

    /** 每任务留最近 {@link JobConstants#RUN_KEEP} 条: 删更老的 (扫描器顺手清超额) */
    @Transactional
    public void pruneRuns(SysJobEntity job) {
        List<SysJobRunEntity> keep = runMapper.selectList(Wrappers.<SysJobRunEntity>lambdaQuery()
                .eq(SysJobRunEntity::getJobId, job.getId())
                .orderByDesc(SysJobRunEntity::getId)
                .last(String.format(JobConstants.SQL_LIMIT_TEMPLATE, JobConstants.RUN_KEEP)));
        if (keep.size() < JobConstants.RUN_KEEP) {
            return;
        }
        Long oldestKept = keep.get(keep.size() - 1).getId();
        // append-only-ok: 拍板「每任务留最近 100 条」的保留期治理 (V260 迁移头注登记)
        runMapper.delete(Wrappers.<SysJobRunEntity>lambdaQuery()
                .eq(SysJobRunEntity::getJobId, job.getId())
                .lt(SysJobRunEntity::getId, oldestKept));
    }
}
