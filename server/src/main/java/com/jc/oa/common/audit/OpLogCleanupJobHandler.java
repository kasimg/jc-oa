package com.jc.oa.common.audit;

import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.JobHandler;
import com.jc.oa.common.job.dto.OpLogCleanupParams;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 操作日志清理任务 (2026-11-14 定时任务刀首批新增 Handler)。
 *
 * <p>删 {@code sys_op_log} 中超保留期的行。append-only 表的保留期治理是红线 18 的点名例外
 * (V260 迁移头注 + {@link OpLogPurgeWriteService} 双登记)。</p>
 *
 * <p>参数 {@link OpLogCleanupParams#retainDays()} 缺省 180: 解析失败由引擎记 fail,
 * 本类只做数值兜底 (<=0 = 参数非法, 走默认不删全表)。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OpLogCleanupJobHandler implements JobHandler<OpLogCleanupParams> {

    private final OpLogPurgeWriteService purgeService;

    @Override
    public String key() {
        return JobConstants.KEY_OP_LOG_CLEANUP;
    }

    @Override
    public Class<OpLogCleanupParams> paramsType() {
        return OpLogCleanupParams.class;
    }

    @Override
    public void execute(OpLogCleanupParams params) {
        int retainDays = params == null || params.retainDays() <= 0
                ? JobConstants.OP_LOG_RETAIN_DAYS_DEFAULT : params.retainDays();
        int deleted = purgeService.purgeOlderThan(retainDays);
        log.info(String.format(JobConstants.LOG_OP_LOG_CLEANUP, deleted, retainDays));
    }
}
