package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.JobHandler;
import com.jc.oa.hros.attendance.AttendanceLeaveExpiryConstants;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 额度种假期到期清零执行侧 (V349): 每日 00:10 定时 + api 启动补跑漏跑日期;
 * 实际扫描/清零/写流水在 {@link AttendanceLeaveExpiryClearWriteService} (同事务, 幂等)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttendanceLeaveExpiryClearRunner implements JobHandler<JobHandler.NoParams> {

    private final AttendanceLeaveExpiryClearWriteService expiryClearService;

    @Override
    public String key() {
        return JobConstants.KEY_LEAVE_EXPIRY_CLEAR;
    }

    @Override
    public Class<NoParams> paramsType() {
        return NoParams.class;
    }

    /** 定时入口 */
    @Override
    public void execute(NoParams params) {
        int cleared = expiryClearService.clearExpired(OaTime.today());
        log.info(AttendanceLeaveExpiryConstants.LOG_EXPIRY_CLEAR_DONE, cleared);
    }

    /** 启动补跑: api 就绪即清一遍已到期额度桶; 失败只 warn 不炸启动, 下次重启自愈 */
    @EventListener(ApplicationReadyEvent.class)
    public void startupCatchUp() {
        try {
            int cleared = expiryClearService.clearExpired(OaTime.today());
            log.info(AttendanceLeaveExpiryConstants.LOG_STARTUP_EXPIRY_CLEAR_DONE, cleared);
        } catch (Exception e) {
            log.warn(AttendanceLeaveExpiryConstants.LOG_STARTUP_EXPIRY_CLEAR_FAIL, e.getMessage());
        }
    }
}