package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.JobHandler;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 人事流程日巡处理器: 每天 02:10 把到离职日的待确认单自动转出 (3→4),
 * 并物理清理回收站中满 30 天的员工快照 (2026-11-14 定时任务刀迁入 sys_job 驱动,
 * 原 @Scheduled 摘除; cron 值随迁移 SQL 落表)。
 * 跑批本体在 {@link PersonnelLifecycleWriteService}, 本类只负责接线与日志。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PersonnelFlowRunner implements JobHandler<JobHandler.NoParams> {

    private final PersonnelLifecycleWriteService lifecycleWriteService;

    @Override
    public String key() {
        return JobConstants.KEY_PERSONNEL_FLOW_SWEEP;
    }

    @Override
    public Class<NoParams> paramsType() {
        return NoParams.class;
    }

    @Override
    public void execute(NoParams params) {
        int left = lifecycleWriteService.sweepLeaveDates();
        int purged = lifecycleWriteService.purgeExpired();
        log.info(PersonnelFlowTexts.LOG_SWEEP, left, purged);
    }
}
