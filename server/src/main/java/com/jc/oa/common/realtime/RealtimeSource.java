package com.jc.oa.common.realtime;

/**
 * 实时事件「脉冲源」: 内核只定接口, 实现落归属域 bean (照 {@code common.permission.ProjectRowsSource}
 * 的「内核定口 / 域侧实现」先例, bean 注册即被扫描器按类型注入)。
 *
 * <p>扫描线程每 {@link RealtimeConstants#SCAN_INTERVAL_MS} 调一次 {@link #pulse()}; 实现只做
 * 「读侧水位比对 + 触发推送」, 不写库、不问细节。实现内部可自行兜底更细粒度异常; 未捕获的
 * {@link RuntimeException} 由扫描引擎逐源捕获记日志 —— 一个源失败不穿轮次、不拖其它源与下一轮。</p>
 */
public interface RealtimeSource {

    /** 一轮脉冲 (同一线程串行调用, 实现无须并发控制; 单实例进程内语义) */
    void pulse();
}
