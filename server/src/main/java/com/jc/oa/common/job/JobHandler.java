package com.jc.oa.common.job;

/**
 * 定时任务处理器接口 (2026-11-14 定时任务刀, 注册表模式)。
 *
 * <p>业务 Handler 住各域包, 启动时由 {@link JobHandlerRegistry} 收集全部 bean 并校验
 * {@link #key()} 唯一; {@code sys_job.job_key} 与注册表一一对应, 表里有行而无 Handler
 * (或反之) 启动即拒 —— 静默漏跑比启动失败难查得多。</p>
 *
 * <p>参数走各 Handler 自己的 record: {@link #paramsType()} 只给类型, 引擎按
 * {@code job.params} jsonb 反序列化后传入, 类型由泛型参数保证一致。
 * 参数解析失败 = 该轮记 fail 并留错误摘要, 不落默认值 —— 默认值静默吞错是
 * 跨层字段对齐事故的头号形态 (AI 可靠性准则 A3)。</p>
 *
 * @param <T> 参数 record 类型; 无参任务用 {@link NoParams}
 */
public interface JobHandler<T> {

    /** 任务唯一键 = sys_job.job_key (小写连字符族, 如 task-reminder) */
    String key();

    /** 参数类型: 引擎按它反序列化 job.params jsonb */
    Class<T> paramsType();

    /** 执行一轮; 参数已解析好。抛异常 = 本轮 fail, 引擎记流水, 不重试不补跑 */
    void execute(T params);

    /** 无参任务的占位参数类型 (空 jsonb 对象反序列化目标) */
    record NoParams() {
    }
}
