package com.jc.oa.common.realtime.service;

import com.jc.oa.common.realtime.EventRegistry;
import com.jc.oa.common.realtime.RealtimeConstants;
import com.jc.oa.common.realtime.RealtimeSource;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 实时事件扫描引擎 (照 {@code common.job.service.JobSchedulerEngine} 自起线程池形态):
 * 单守护线程每 {@link RealtimeConstants#SCAN_INTERVAL_MS} 跑一轮, 串行调全部
 * {@link RealtimeSource#pulse()}; 每 {@link RealtimeConstants#HEARTBEAT_INTERVAL_MS} 向全部连接
 * 发一次心跳注释帧。
 *
 * <p>刻意不进 {@code sys_job}/JobHandler: 引擎为分钟级 cron, 撑不住 2s 周期。
 * 逐源 catch + warn, 一轮内一个源失败不拖其它源、不终止线程; 重启自愈 = 前端断线重连后补拉。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimeEngine {

    private final List<RealtimeSource> sources;
    private final EventRegistry registry;

    /** 单线程 = 各源状态无须加锁 (同一线程串行 pulse); 守护线程不阻停机 */
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, RealtimeConstants.THREAD_NAME);
        thread.setDaemon(true);
        return thread;
    });

    /** 上次心跳时刻 (只由扫描线程读写) */
    private long lastHeartbeatAt = System.currentTimeMillis();

    @PostConstruct
    void start() {
        executor.scheduleWithFixedDelay(this::round, RealtimeConstants.SCAN_INTERVAL_MS,
                RealtimeConstants.SCAN_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }

    /** 一轮: 逐源脉冲 (逐源兜底) + 到点心跳; 轮级再兜一层, 任何未预期异常都不终止调度 */
    private void round() {
        try {
            pulseAll();
            heartbeatIfDue();
        } catch (RuntimeException e) {  // 轮级兜底: scheduleWithFixedDelay 遇未捕获异常会停摆, 下一轮必须继续
            log.warn(RealtimeConstants.WARN_ROUND_FAIL, e.getMessage(), e);
        }
    }

    private void pulseAll() {
        for (RealtimeSource source : sources) {
            try {
                source.pulse();
            } catch (RuntimeException e) {  // 单源失败不穿轮次, 下一轮继续
                log.warn(RealtimeConstants.WARN_PULSE_FAIL, source.getClass().getSimpleName(), e);
            }
        }
    }

    private void heartbeatIfDue() {
        long now = System.currentTimeMillis();
        if (now - lastHeartbeatAt >= RealtimeConstants.HEARTBEAT_INTERVAL_MS) {
            lastHeartbeatAt = now;
            registry.heartbeat();
        }
    }
}
