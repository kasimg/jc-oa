package com.jc.oa.common.realtime;

import com.jc.oa.common.base.handler.OaJsonb;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 进程内 SSE 连接表 (单实例部署口径): {@code userId -> Set<SseEmitter>} (同一人多标签页多连接)。
 *
 * <p>语义:
 * <ul>
 *   <li>连接建立即发一行注释帧 {@code : connected} (前端可确认通道可用, 冒烟读首块)。</li>
 *   <li>定向事件 {@code {"type":"message"}} 只发该用户全部连接, 无连接 no-op (不建表项)。</li>
 *   <li>域失效 {@code {"type":"data-changed","domain":...}} 广播全部连接。</li>
 *   <li>断连 (完成/超时/出错/发送失败) 只摘该连接, 不抛到扫描线程; 用户连接集空则整项移除。</li>
 * </ul>
 *
 * <p>事件不带业务内容: 前端收到后自行重拉数据 (幂等), 故重复推送无害。多实例部署时需换外部
 * 广播 (Redis pub/sub 等), 本表只在单 JVM 内有效。</p>
 */
@Slf4j
@Component
public class EventRegistry {

    /** 连接表 (用户 id → 该用户全部在线连接; 并集语义, 迭代弱一致) */
    private final Map<Long, Set<SseEmitter>> connections = new ConcurrentHashMap<>();

    /** 建立一条连接并登记; 首帧注释发送失败则当场摘除 (浏览器已断) */
    public SseEmitter open(Long userId) {
        SseEmitter emitter = new SseEmitter(RealtimeConstants.STREAM_TIMEOUT_MS);
        emitter.onCompletion(() -> remove(userId, emitter));
        emitter.onTimeout(() -> remove(userId, emitter));
        emitter.onError(error -> remove(userId, emitter));
        connections.compute(userId, (key, emitters) -> {
            Set<SseEmitter> set = emitters == null ? ConcurrentHashMap.newKeySet() : emitters;
            set.add(emitter);
            return set;
        });
        send(userId, emitter, SseEmitter.event().comment(RealtimeConstants.CONNECTED_TEXT));
        return emitter;
    }

    /** 定向推送「有新消息」信号 (不带内容); 目标用户无在线连接 = no-op */
    public void pushMessage(Long userId) {
        Set<SseEmitter> emitters = connections.get(userId);
        if (CollectionUtils.isEmpty(emitters)) {
            return;
        }
        String body = OaJsonb.write(Map.of(RealtimeConstants.KEY_TYPE, RealtimeConstants.TYPE_MESSAGE));
        for (SseEmitter emitter : List.copyOf(emitters)) {
            send(userId, emitter, SseEmitter.event().data(body));
        }
    }

    /** 广播「某域数据已变」信号 (全部在线连接) */
    public void broadcast(String domain) {
        String body = OaJsonb.write(Map.of(RealtimeConstants.KEY_TYPE, RealtimeConstants.TYPE_DATA_CHANGED,
                RealtimeConstants.KEY_DOMAIN, domain));
        for (Map.Entry<Long, Set<SseEmitter>> entry : connections.entrySet()) {
            for (SseEmitter emitter : List.copyOf(entry.getValue())) {
                send(entry.getKey(), emitter, SseEmitter.event().data(body));
            }
        }
    }

    /** 心跳注释帧 (防网关空闲断流; 前端忽略注释帧) */
    public void heartbeat() {
        for (Map.Entry<Long, Set<SseEmitter>> entry : connections.entrySet()) {
            for (SseEmitter emitter : List.copyOf(entry.getValue())) {
                send(entry.getKey(), emitter, SseEmitter.event().comment(RealtimeConstants.HEARTBEAT_TEXT));
            }
        }
    }

    /** 发送单点: 失败 (对端已断/已终态) 只摘本连接并收尾, 不外抛 */
    private void send(Long userId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException e) {
            log.warn(RealtimeConstants.WARN_SEND_FAIL, e.getMessage());
            remove(userId, emitter);
            emitter.complete();
        }
    }

    /** 摘除连接; 该用户连接集空则整个键移除 (避免空集常驻) */
    private void remove(Long userId, SseEmitter emitter) {
        connections.computeIfPresent(userId, (key, emitters) -> {
            emitters.remove(emitter);
            return emitters.isEmpty() ? null : emitters;
        });
    }
}
