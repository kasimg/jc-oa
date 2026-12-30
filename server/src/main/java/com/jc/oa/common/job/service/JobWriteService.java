package com.jc.oa.common.job.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.job.JobErrorCode;
import com.jc.oa.common.job.dto.JobRequest;
import com.jc.oa.common.job.dto.JobView;
import com.jc.oa.common.job.entity.SysJobEntity;
import com.jc.oa.common.job.mapper.SysJobMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 定时任务写服务 (管理面): 改 cron / 开关 / 参数, 立即执行。
 *
 * <p>改 cron 必重算 next_fire_time —— 不重算会让旧时刻继续生效一轮 (改频率后先跑一次老时点)。
 * 关开关不动 next_fire_time (引擎只扫 enabled, 再开启时由扫描自然对齐)。</p>
 *
 * <p>手动执行委托 {@link JobSchedulerEngine#triggerManually}: 与定时触发同一条代码路
 * (同互斥、同一条 run 历史), 不另起一套执行。</p>
 */
@Service
@RequiredArgsConstructor
public class JobWriteService {

    private final SysJobMapper jobMapper;
    private final JobQueryService queryService;
    private final JobSchedulerEngine engine;
    private final JobValidator validator;

    /** 编辑: cron / enabled / params 三字段, null = 不改; cron 改了重算下次触发 */
    @Transactional
    public JobView.Row update(Long id, JobRequest.Update req) {
        SysJobEntity job = JobErrorCode.JOB_NOT_FOUND.require(queryService.findOrNull(id));
        validator.requireCronValidOrNull(req.cron());
        validator.requireParamsParsable(job.getJobKey(), req.params());
        jobMapper.update(null, Wrappers.<SysJobEntity>lambdaUpdate()
                .eq(SysJobEntity::getId, id)
                .set(req.cron() != null, SysJobEntity::getCron, req.cron())
                .set(req.cron() != null, SysJobEntity::getNextFireTime, JobQueryService.nextOf(req.cron()))
                .set(req.enabled() != null, SysJobEntity::getEnabled, req.enabled())
                .set(req.params() != null, SysJobEntity::getParams, req.params()));
        return JobView.Row.of(queryService.findOrNull(id));
    }

    /** 立即执行 (异步): 提交即返回, 结果进执行历史 */
    public void run(Long id) {
        engine.triggerManually(id);
    }
}
