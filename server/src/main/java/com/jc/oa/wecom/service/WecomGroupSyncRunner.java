package com.jc.oa.wecom.service;

import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.JobHandler;
import com.jc.oa.wecom.WecomConstants;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 企微客户群清单定时刷新 (sys_job: wecom-groups-sync, 每 15 分钟):
 * 全量拉取成功后原子替换内存快照, 失败由任务引擎记 fail 且保留旧快照。
 * 应用启动就绪时预热一次, 让外部首个请求直接读快照。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WecomGroupSyncRunner implements JobHandler<JobHandler.NoParams> {

    private final WecomProvider provider;

    @Override
    public String key() {
        return JobConstants.KEY_WECOM_GROUPS_SYNC;
    }

    @Override
    public Class<NoParams> paramsType() {
        return NoParams.class;
    }

    @Override
    public void execute(NoParams params) {
        log.info(WecomConstants.LOG_GROUP_SYNCED, provider.refreshGroups().groups().size());
    }

    /** 启动预热: 未配置/上游暂不可用只记 warn 不炸启动, 首个请求仍有同步兜底与后续定时重试 */
    @EventListener(ApplicationReadyEvent.class)
    public void startupRefresh() {
        try {
            execute(null);
        } catch (RuntimeException e) {
            log.warn(WecomConstants.LOG_GROUP_SYNC_STARTUP_FAILED, e.getMessage());
        }
    }
}