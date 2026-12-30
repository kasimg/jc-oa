package com.jc.oa.common.job.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.JobHandler;
import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.entity.SysJobEntity;
import com.jc.oa.common.job.mapper.SysJobMapper;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 任务注册表 (2026-11-14 定时任务刀): 启动时收集全部 {@link JobHandler} bean,
 * 校验 key 唯一 + 与 sys_job 表行双向一一对应。
 *
 * <p>双向校验是刻意的: 表里有行而没 Handler = 任务静默不跑 (最坏形态);
 * 有 Handler 而表里没行 = 写了却没生效。两者都不许静默, 启动即拒。</p>
 *
 * <p>用 {@link ApplicationReadyEvent} 而非构造期校验: 构造期 sys_job 表可能还没迁移完
 * (Flyway 在数据源初始化阶段跑, 但 bean 构造顺序不保证), ready 事件是事务与迁移都完成的时点。
 * 该事件是生命周期钩子, 红线 19e 明确豁免。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JobHandlerRegistry {

    private final List<JobHandler<?>> handlers;
    private final SysJobMapper jobMapper;

    /** key → Handler (启动校验后填充; execute 侧只读) */
    private Map<String, JobHandler<?>> byKey = new TreeMap<>();

    @EventListener(ApplicationReadyEvent.class)
    public void validate() {
        Map<String, JobHandler<?>> map = buildHandlerMap();
        checkRowsHaveHandler(map);
        this.byKey = map;
        log.info(JobConstants.LOG_REGISTRY_READY, map.size());
    }

    /** 注册表构建: 同 key 重复注册即拒; 每个 key 必有一行 sys_job 兜底 */
    private Map<String, JobHandler<?>> buildHandlerMap() {
        Map<String, JobHandler<?>> map = new TreeMap<>();
        for (JobHandler<?> handler : handlers) {
            if (map.put(handler.key(), handler) != null) {
                throw new IllegalStateException(String.format(JobConstants.LOG_DUPLICATE_KEY, handler.key()));
            }
        }
        for (String key : map.keySet()) {
            SysJobEntity row = jobMapper.selectOne(Wrappers.<SysJobEntity>lambdaQuery()
                    .eq(SysJobEntity::getJobKey, key));
            if (row == null) {
                throw new IllegalStateException(String.format(JobConstants.LOG_HANDLER_NO_ROW, key));
            }
        }
        return map;
    }

    /** 反向: sys_job 有行但无 Handler 即拒 (漏注册) */
    private void checkRowsHaveHandler(Map<String, JobHandler<?>> map) {
        for (SysJobEntity row : jobMapper.selectList(Wrappers.<SysJobEntity>lambdaQuery())) {
            if (!map.containsKey(row.getJobKey())) {
                throw new IllegalStateException(String.format(JobConstants.LOG_NO_HANDLER, row.getJobKey()));
            }
        }
    }

    /** 按 key 取 Handler; 未注册返回 null (调用方折未知 key 错误) */
    public JobHandler<?> findOrNull(String key) {
        return byKey.get(key);
    }
}
