package com.jc.oa.task.service;

import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.JobHandler;
import com.jc.oa.task.TaskConstants;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 任务提醒扫描处理器: 每分钟第 0 秒扫一轮到期计划行 (2026-11-14 定时任务刀迁入 sys_job 驱动,
 * 原 @Scheduled 摘除; cron 值随迁移 SQL 落表 = 单源, 改频率不再改代码)。
 * 跑批本体在 {@link TaskReminderWriteService#fireDue}, 本类只负责接线与日志。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TaskReminderRunner implements JobHandler<JobHandler.NoParams> {

    private final TaskReminderWriteService reminderWriteService;

    @Override
    public String key() {
        return JobConstants.KEY_TASK_REMINDER;
    }

    @Override
    public Class<NoParams> paramsType() {
        return NoParams.class;
    }

    @Override
    public void execute(NoParams params) {
        TaskReminderWriteService.ScanResult result = reminderWriteService.fireDue();
        log.info(TaskConstants.LOG_REMINDER_ROUND, result.fired(), result.scanned());
    }
}
