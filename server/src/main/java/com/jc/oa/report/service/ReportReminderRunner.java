package com.jc.oa.report.service;

import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.JobHandler;
import com.jc.oa.report.ReportConstants;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 工作汇报每日提醒处理器: 每分钟第 0 秒驱动, 截止日 09:00 起每天扫一次
 * (2026-11-14 定时任务刀迁入 sys_job 驱动, 原 @Scheduled 摘除; V287 起口径 = 截止日 09:00,
 * 只发「截止日就是今天、且那一篇还没交」的人)。
 * 跑批本体在 {@link ReportReminderWriteService#fireDue}, 本类只负责接线与日志。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ReportReminderRunner implements JobHandler<JobHandler.NoParams> {

    private final ReportReminderWriteService reminderWriteService;

    @Override
    public String key() {
        return JobConstants.KEY_REPORT_REMINDER;
    }

    @Override
    public Class<NoParams> paramsType() {
        return NoParams.class;
    }

    @Override
    public void execute(NoParams params) {
        ReportReminderWriteService.ScanResult result = reminderWriteService.fireDue();
        log.info(ReportConstants.LOG_REMIND_ROUND, result.fired(), result.missing(),
                result.created());
    }
}
