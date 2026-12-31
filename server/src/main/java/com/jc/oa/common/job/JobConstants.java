package com.jc.oa.common.job;

/**
 * 定时任务常量 (V260 sys_job / sys_job_run)。
 *
 * <p>本刀 (2026-11-14) 把 4 个存量 {@code @Scheduled} 的 cron 常量迁进迁移 SQL
 * (sys_job.cron 成为单源), 原域 Constants 里的 CRON 常量随迁移同批删除 ——
 * 表里一行一个任务, 改频率 = 改表, 不再改代码重发版。</p>
 */
public final class JobConstants {

    private JobConstants() {
    }

    /** 触发类型: 定时 (引擎扫描到期) */
    public static final String TRIGGER_SCHEDULE = "schedule";
    /** 触发类型: 手动 (管理面立即执行) */
    public static final String TRIGGER_MANUAL = "manual";

    /** 执行结果: 成功 */
    public static final String STATUS_SUCCESS = "success";
    /** 执行结果: 失败 (Handler 抛异常或参数解析失败) */
    public static final String STATUS_FAIL = "fail";
    /** 执行结果: 跳过 (同任务上一轮还在跑) */
    public static final String STATUS_SKIPPED = "skipped";
    /** 执行结果: 错过 (next_fire_time 落后超一个触发周期, 不补跑) */
    public static final String STATUS_MISSED = "missed";

    /** 每任务保留的执行流水条数 (扫描器顺手清超额) */
    public static final int RUN_KEEP = 100;

    /** 引擎线程池大小 (任务个位数, 3 足够且不会把库打满) */
    public static final int POOL_SIZE = 3;
    /** 停机等待在途任务收尾上限 (秒) */
    public static final long SHUTDOWN_WAIT_SECONDS = 10L;

    /** 扫描周期: 每分钟对齐 0 秒扫一轮 */
    public static final String SCAN_CRON = "0 * * * * *";

    /** SQL 尾段模板 (条数上限; 禁 `+` 拼字面量, 走 String.format) */
    public static final String SQL_LIMIT_TEMPLATE = "limit %d";

    /** 无参任务参数占位 jsonb (引擎对空 params 的兜底, 与迁移 DEFAULT 一致) */
    public static final String EMPTY_PARAMS = "{}";

    /** 错误摘要截断长度 (列宽 500, 留余量) */
    public static final int ERROR_BRIEF_MAX = 480;

    /** 操作日志清理默认保留天数 (参数缺省) */
    public static final int OP_LOG_RETAIN_DAYS_DEFAULT = 180;

    /** 权限点: 定时任务管理 (新域轨小写点分, 同 sysadmin.datascope 形)。读写共用一点 ——
     *  能看任务定义就能改它, 本仓没有「只看不改」的岗位。常量住内核: common.job 的 controller
     *  引用它, 若放业务域常量类 = 内核反向 import 业务域 (跨域 import 纪律拦)。 */
    public static final String JOB_MANAGE_POINT = "sysadmin.job";

    /** 任务 key: 存量 4 任务 + 日志清理 + 企微群清单刷新 + 假期到期清零 (与 V260/V298/V349 种子行一一对应) */
    public static final String KEY_LEAVE_AUTO_GRANT = "leave-auto-grant";
    public static final String KEY_LEAVE_EXPIRY_CLEAR = "leave-expiry-clear";
    public static final String KEY_PERSONNEL_FLOW_SWEEP = "personnel-flow-sweep";
    public static final String KEY_TASK_REMINDER = "task-reminder";
    public static final String KEY_REPORT_REMINDER = "report-reminder";
    public static final String KEY_OP_LOG_CLEANUP = "op-log-cleanup";
    public static final String KEY_WECOM_GROUPS_SYNC = "wecom-groups-sync";

    /** 日志文案模板 (String.format) */
    public static final String LOG_ROUND = "定时任务轮次: 到期 %d, 执行 %d, 跳过 %d, 错过 %d, 失败 %d";
    public static final String LOG_HANDLER_FAIL = "定时任务失败 job=%s key=%s: %s";
    public static final String LOG_SHUTDOWN_TIMEOUT = "定时任务线程池等待 {}s 后仍有在途任务, 执行强制中断";
    public static final String LOG_SHUTDOWN_INTERRUPTED = "定时任务线程池等待停机时被中断, 执行强制中断: {}";
    public static final String LOG_REGISTRY_READY = "定时任务注册表就绪: {} 个 Handler 与 sys_job 一一对应";
    public static final String LOG_DUPLICATE_KEY = "JobHandler key 重复: %s";
    public static final String LOG_NO_HANDLER = "sys_job 有行但无对应 Handler (启动拒): %s";
    public static final String LOG_HANDLER_NO_ROW = "Handler 无对应 sys_job 行 (启动拒): %s";
    public static final String LOG_OP_LOG_CLEANUP = "操作日志清理: 删除 %d 条 (保留 %d 天)";
    public static final String ERR_PARAM_PARSE = "任务参数解析失败: %s";
    public static final String ERR_UNKNOWN_KEY = "未知任务 key: %s";
    public static final String ERR_CRON_INVALID = "cron 表达式非法: %s";
}
