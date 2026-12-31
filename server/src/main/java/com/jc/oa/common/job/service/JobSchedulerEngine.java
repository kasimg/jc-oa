package com.jc.oa.common.job.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.JobErrorCode;
import com.jc.oa.common.job.JobHandler;
import com.jc.oa.common.job.entity.SysJobEntity;
import com.jc.oa.common.job.mapper.SysJobMapper;
import jakarta.annotation.PreDestroy;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

/**
 * 定时任务引擎 (2026-11-14 定时任务刀): 每分钟扫一轮到期任务。
 *
 * <p>语义 (拍板共识):
 * <ul>
 *   <li>到期 = {@code next_fire_time <= now} 且 enabled; {@code next_fire_time} 为 null 只初始化不执行
 *       (迁移/重启后不补跑存量任务)。</li>
 *   <li>同任务互斥: 上一轮还在跑 → 本轮记 skipped 并推进下次时间, 不并发。</li>
 *   <li>missed: {@code next_fire_time} 落后 now 超过一个触发周期 → 记 missed, 推到下一未来点, 不补跑
 *       (dev 槽停机一夜后不雪崩)。</li>
 *   <li>3 线程池: 任务个位数, 3 并发足够且不把连接池打满; 一轮扫描只提交不等结果。</li>
 *   <li>每任务留最近 {@link JobConstants#RUN_KEEP} 条 run 流水, 扫描器顺手清超额。</li>
 * </ul>
 *
 * <p>引擎只编排, 一切 DB 写走 {@link JobRunWriteService} (红线 19c); 业务执行全委托
 * {@link JobHandler}, 参数按 Handler 自己的 record 反序列化 (解析失败 = 该轮 fail, 不落默认值)。</p>
 */
@Slf4j
@Component
public class JobSchedulerEngine {

    private final SysJobMapper jobMapper;
    private final JobHandlerRegistry registry;
    private final JobRunWriteService runWriteService;
    private final ExecutorService pool = Executors.newFixedThreadPool(JobConstants.POOL_SIZE);
    /** 正在执行的任务 id 集 (同任务互斥; 进程内单实例语义, 多实例上框架时换 advisory lock) */
    private final Set<Long> running = ConcurrentHashMap.newKeySet();

    public JobSchedulerEngine(SysJobMapper jobMapper, JobHandlerRegistry registry,
            JobRunWriteService runWriteService) {
        this.jobMapper = jobMapper;
        this.registry = registry;
        this.runWriteService = runWriteService;
    }

    /** 容器停机优雅关闭调度线程池 (限时等待在途任务收尾, 超时强制中断) */
    @PreDestroy
    public void shutdown() {
        pool.shutdown();
        try {
            if (!pool.awaitTermination(JobConstants.SHUTDOWN_WAIT_SECONDS, TimeUnit.SECONDS)) {
                log.warn(JobConstants.LOG_SHUTDOWN_TIMEOUT, JobConstants.SHUTDOWN_WAIT_SECONDS);
                pool.shutdownNow();
            }
        } catch (InterruptedException e) {
            log.warn(JobConstants.LOG_SHUTDOWN_INTERRUPTED, e.getMessage());
            Thread.currentThread().interrupt();
            pool.shutdownNow();
        }
    }

    /** 每分钟第 0 秒扫一轮 (唯一调度入口; 单行异常不掐整轮, 下一分钟继续) */
    @Scheduled(cron = JobConstants.SCAN_CRON)
    public void tick() {
        LocalDateTime now = OaTime.now();
        List<SysJobEntity> jobs = dueJobs(now);
        AtomicInteger fired = new AtomicInteger();
        AtomicInteger skipped = new AtomicInteger();
        AtomicInteger missed = new AtomicInteger();
        for (SysJobEntity job : jobs) {
            try {
                dispatch(job, now, fired, skipped, missed);
            } catch (RuntimeException e) {  // 单行异常不掐整轮扫描, 下一分钟继续 (只影响本行)
                log.warn(String.format(JobConstants.LOG_HANDLER_FAIL, job.getId(), job.getJobKey(), e.getMessage()), e);
            }
        }
        jobs.forEach(runWriteService::pruneRuns);
        log.info(String.format(JobConstants.LOG_ROUND, jobs.size(), fired.get(), skipped.get(), missed.get(),
                jobs.size() - fired.get() - skipped.get() - missed.get()));
    }

    /** 到期行: enabled + next_fire_time 非空且 <= now (扫描器模式的唯一查据) */
    private List<SysJobEntity> dueJobs(LocalDateTime now) {
        return jobMapper.selectList(Wrappers.<SysJobEntity>lambdaQuery()
                .eq(SysJobEntity::getEnabled, Boolean.TRUE)
                .isNotNull(SysJobEntity::getNextFireTime)
                .le(SysJobEntity::getNextFireTime, now));
    }

    /** 单行分派: 判 missed / 互斥 skip / 提交执行, 并推进 next_fire_time */
    private void dispatch(SysJobEntity job, LocalDateTime now, AtomicInteger fired, AtomicInteger skipped,
            AtomicInteger missed) {
        CronExpression cron = parseOrNull(job.getCron());
        if (cron == null) {
            // cron 非法: 不推进 next_fire_time (留着让管理面看见并修), 只记 fail
            runWriteService.record(job, JobConstants.TRIGGER_SCHEDULE, JobConstants.STATUS_FAIL,
                    String.format(JobConstants.ERR_CRON_INVALID, job.getCron()), 0L, now);
            return;
        }
        LocalDateTime due = job.getNextFireTime();
        LocalDateTime next = cron.next(now);
        LocalDateTime afterDue = cron.next(due);
        if (next == null || (afterDue != null && afterDue.isBefore(now))) {
            // 落后超一个触发周期: 记 missed, 推到下一未来点, 不执行
            runWriteService.record(job, JobConstants.TRIGGER_SCHEDULE, JobConstants.STATUS_MISSED, null, 0L, now);
            missed.incrementAndGet();
        } else if (!running.add(job.getId())) {
            // 上一轮还在跑: 记 skipped, 推进时间 (本轮放弃)
            runWriteService.record(job, JobConstants.TRIGGER_SCHEDULE, JobConstants.STATUS_SKIPPED, null, 0L, now);
            skipped.incrementAndGet();
        } else {
            submit(job, JobConstants.TRIGGER_SCHEDULE, now);
            fired.incrementAndGet();
        }
        runWriteService.advanceNext(job.getId(), next);
    }

    /** 手动触发 (管理面): 与定时同一条代码路 —— 同互斥, 同一条 run 历史 */
    public void triggerManually(Long jobId) {
        SysJobEntity job = JobErrorCode.JOB_NOT_FOUND.require(jobMapper.selectById(jobId));
        LocalDateTime now = OaTime.now();
        if (!running.add(jobId)) {
            runWriteService.record(job, JobConstants.TRIGGER_MANUAL, JobConstants.STATUS_SKIPPED, null, 0L, now);
            throw JobErrorCode.JOB_RUNNING.of();
        }
        submit(job, JobConstants.TRIGGER_MANUAL, now);
    }

    /** 提交到线程池执行 (异步): 结果只落 run 流水与 last_status, 不回传调用方 */
    private void submit(SysJobEntity job, String triggerType, LocalDateTime startedAt) {
        pool.submit(() -> {
            long begin = System.currentTimeMillis();
            try {
                JobHandler<?> handler = registry.findOrNull(job.getJobKey());
                if (handler == null) {
                    runWriteService.record(job, triggerType, JobConstants.STATUS_FAIL,
                            String.format(JobConstants.ERR_UNKNOWN_KEY, job.getJobKey()), 0L, startedAt);
                    return;
                }
                run(handler, parseParams(job, handler));
                runWriteService.record(job, triggerType, JobConstants.STATUS_SUCCESS, null,
                        System.currentTimeMillis() - begin, startedAt);
            } catch (RuntimeException e) {  // Handler 失败 = 本轮 fail 落流水, 不外抛不重试 (拍板: 不做 misfire 补跑)
                log.warn(String.format(JobConstants.LOG_HANDLER_FAIL, job.getId(), job.getJobKey(), e.getMessage()), e);
                runWriteService.record(job, triggerType, JobConstants.STATUS_FAIL, brief(e.getMessage()),
                        System.currentTimeMillis() - begin, startedAt);
            } finally {
                running.remove(job.getId());
            }
        });
    }

    /** 泛型执行桥 (JobHandler&lt;T&gt; 的 T 运行期已擦除, 参数由 parseParams 按同一 Class 反序列化) */
    @SuppressWarnings("unchecked")
    private static void run(JobHandler<?> handler, Object params) {
        ((JobHandler<Object>) handler).execute(params);
    }

    /** job.params jsonb → Handler 参数 record; 解析失败抛 ISE 折 fail (不落默认值) */
    private static Object parseParams(SysJobEntity job, JobHandler<?> handler) {
        String json = OaTexts.hasText(job.getParams()) ? job.getParams() : JobConstants.EMPTY_PARAMS;
        Object parsed = OaJsonb.readOrNull(json, handler.paramsType());
        if (parsed == null) {
            throw JobErrorCode.JOB_PARAMS_INVALID.of();
        }
        return parsed;
    }

    /** cron 解析; 非法返回 null (保存时已校验, 表内脏值只可能来自直接改库) */
    private static CronExpression parseOrNull(String cron) {
        if (!OaTexts.hasText(cron) || !CronExpression.isValidExpression(cron)) {
            return null;
        }
        return CronExpression.parse(cron);
    }

    private static String brief(String message) {
        if (!OaTexts.hasText(message)) {
            return null;
        }
        return message.length() <= JobConstants.ERROR_BRIEF_MAX
                ? message : message.substring(0, JobConstants.ERROR_BRIEF_MAX);
    }
}
