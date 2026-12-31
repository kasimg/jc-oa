package com.jc.oa.common.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * {@link EventRegistry} 单用户 SSE 连接上限与淘汰顺序单测 (工单 08)。
 */
class EventRegistryTest {

    @Test
    @DisplayName("默认单用户连接上限为 8: 打开第 9 条时关闭并移除最早建立的第 1 条")
    void defaultCapIsEightAndEvictsOldest() {
        EventRegistry registry = new EventRegistry(new RealtimeProps(RealtimeConstants.DEFAULT_MAX_CONNECTIONS_PER_USER));
        List<SseEmitter> emitters = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            emitters.add(registry.open(100L));
        }
        // 第 1 条已被 complete() 关闭, 再次 send 必抛 IllegalStateException
        assertThatThrownBy(() -> emitters.get(0).send(SseEmitter.event().comment("probe")))
                .isInstanceOf(IllegalStateException.class);
        // 第 2..9 条仍处于活跃状态, 可正常写入早帧且 pushMessage 正常执行
        for (int i = 1; i < 9; i++) {
            SseEmitter active = emitters.get(i);
            assertThat(active).isNotNull();
            try {
                active.send(SseEmitter.event().comment("probe"));
            } catch (Exception e) {
                throw new AssertionError("期望第 " + (i + 1) + " 条连接保持活跃", e);
            }
        }
        registry.pushMessage(100L);
    }

    @Test
    @DisplayName("自定义上限为 2: 打开第 3 条仅踢出第 1 条, 不同用户互不影响")
    void customCapEvictsFifoPerUser() {
        EventRegistry registry = new EventRegistry(new RealtimeProps(2));
        SseEmitter u1a = registry.open(1L);
        SseEmitter u1b = registry.open(1L);
        SseEmitter u2a = registry.open(2L);

        SseEmitter u1c = registry.open(1L);
        assertThatThrownBy(() -> u1a.send(SseEmitter.event().comment("probe")))
                .isInstanceOf(IllegalStateException.class);

        // u1b / u1c / u2a 均未受影响
        try {
            u1b.send(SseEmitter.event().comment("probe"));
            u1c.send(SseEmitter.event().comment("probe"));
            u2a.send(SseEmitter.event().comment("probe"));
        } catch (Exception e) {
            throw new AssertionError("未超限连接不应被关闭", e);
        }
    }

    @Test
    @DisplayName("已断连的旧连接被摘除后, 后续新连接不会误踢活跃连接")
    void disconnectedConnectionDoesNotCauseFalseEviction() {
        EventRegistry registry = new EventRegistry(new RealtimeProps(2));
        SseEmitter first = registry.open(7L);
        SseEmitter second = registry.open(7L);
        first.complete();
        SseEmitter third = registry.open(7L);

        try {
            second.send(SseEmitter.event().comment("probe"));
            third.send(SseEmitter.event().comment("probe"));
        } catch (Exception e) {
            throw new AssertionError("first 已主动断连, second 与 third 应保持活跃", e);
        }
    }
}
