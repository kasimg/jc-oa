package com.jc.oa.common.realtime;

/**
 * 实时事件通道共享常量 (扫描间隔/心跳/事件 JSON 键与类型/响应头/日志文案单源)。
 * 前端按 {@link #KEY_TYPE} 白名单分发, 未知域忽略。
 */
public final class RealtimeConstants {

    /** 扫描线程一轮的间隔 (2s: 消息与项目域失效的最大延迟) */
    public static final long SCAN_INTERVAL_MS = 2000L;
    /** 心跳注释帧间隔 (须 < 60s, 防 nginx/网关空闲断流) */
    public static final long HEARTBEAT_INTERVAL_MS = 25000L;
    /** SseEmitter 超时 = 0 (容器语义 = 不超时, 连到断线/登出为止) */
    public static final long STREAM_TIMEOUT_MS = 0L;
    /** 单用户并发 SSE 连接默认上限 (超出时按 FIFO 关闭并移除最早连接) */
    public static final int DEFAULT_MAX_CONNECTIONS_PER_USER = 8;
    /** 扫描线程名 (排障定位) */
    public static final String THREAD_NAME = "realtime-scan";

    /** 事件类型: 有新站内信 (定向推给收件人, 不带内容) */
    public static final String TYPE_MESSAGE = "message";
    /** 事件类型: 某域数据已变 (全连接广播, 前端自行重拉) */
    public static final String TYPE_DATA_CHANGED = "data-changed";
    /** 事件 JSON 键: 类型 / 域 */
    public static final String KEY_TYPE = "type";
    public static final String KEY_DOMAIN = "domain";
    /** 域标识: 项目域 (prj_project + prj_pricing) */
    public static final String DOMAIN_PROJECTS = "projects";

    /** 建连首帧注释 (冒烟读首块用) / 心跳注释 */
    public static final String CONNECTED_TEXT = "connected";
    public static final String HEARTBEAT_TEXT = "ping";

    /** 反代不缓冲本响应 (nginx 未配 proxy_buffering off 时的兜底) */
    public static final String HEADER_NO_BUFFERING = "X-Accel-Buffering";
    public static final String HEADER_NO_BUFFERING_VALUE = "no";

    /** 事件流端点路径 (与前端 EventSource 地址同源) */
    public static final String PATH_EVENTS = "/events";

    /** 运行期日志 */
    public static final String WARN_SEND_FAIL = "实时事件发送失败, 摘除连接: {}";
    public static final String WARN_EVICT_OLDEST = "实时事件单用户连接超限 ({}), 关闭最早连接: userId={}";
    public static final String WARN_PULSE_FAIL = "实时扫描源执行失败: {}";
    public static final String WARN_ROUND_FAIL = "实时扫描轮次异常, 下一轮继续: {}";

    private RealtimeConstants() {
    }
}
